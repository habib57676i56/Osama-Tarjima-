package com.example.ui.viewmodel

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.annotation.OptIn
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.example.data.local.AppDatabase
import com.example.data.local.CustomGlossaryEntity
import com.example.data.local.PreferencesRepository
import com.example.data.local.SubtitleSegmentEntity
import com.example.data.local.VideoItemEntity
import com.example.data.local.VideoRepository
import com.example.engine.AudioExtractorEngine
import com.example.engine.BrowserAudioCaptureBus
import com.example.engine.CaptureAudioMode
import com.example.engine.CapturedSpeechChunk
import com.example.engine.ModelDownloadManager
import com.example.engine.OfflineDubbingEngine
import com.example.engine.OfflineTranslationEngine
import com.example.engine.RealTimeVideoPipeline
import com.example.engine.SpeakerAudioAnalyzer
import com.example.engine.SrtExporter
import com.example.engine.StreamHeaderStore
import com.example.engine.VideoExportEngine
import com.example.engine.WhisperAsrEngine
import com.example.model.AiModelSpec
import com.example.model.AppPreferences
import com.example.model.AppUiLanguage
import com.example.model.ModelCatalog
import com.example.model.ModelDownloadState
import com.example.model.PipelineStatus
import com.example.model.SourceLanguage
import com.example.model.SubtitleStyle
import com.example.model.TargetLanguage
import com.example.model.VideoExportMode
import com.example.model.VideoExportState
import com.example.model.VoiceGender
import com.example.model.WhisperTier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class BrowserLiveTranslationState(
    val isCapturing: Boolean = false,
    val captureMode: CaptureAudioMode = CaptureAudioMode.NONE,
    val isProcessing: Boolean = false,
    val whisperMissing: Boolean = false,
    val originalText: String = "",
    val translatedText: String = "",
    val detectedLangCode: String = "",
    val detectedSpeakerGender: VoiceGender? = null,
    val dubbingEnabled: Boolean = false,
    val errorMessage: String = ""
)

private data class BrowserDubRequest(
    val text: String,
    val targetLanguage: TargetLanguage,
    val voiceGender: VoiceGender,
    val volume: Float,
    val speed: Float,
    val isInternalCapture: Boolean
)

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val database = AppDatabase.getInstance(application)
    private val preferencesRepo = PreferencesRepository(application)
    private val videoRepo = VideoRepository(
        database.videoDao(),
        database.subtitleDao(),
        database.glossaryDao()
    )

    val downloadManager = ModelDownloadManager(application)
    private val audioExtractor = AudioExtractorEngine(application)
    private val whisperAsr = WhisperAsrEngine(downloadManager)
    private val translationEngine = OfflineTranslationEngine(videoRepo)
    private val dubbingEngine = OfflineDubbingEngine(application, downloadManager)
    private val videoExportEngine = VideoExportEngine(application, dubbingEngine)

    private val pipeline = RealTimeVideoPipeline(
        videoRepository = videoRepo,
        audioExtractor = audioExtractor,
        whisperAsr = whisperAsr,
        translationEngine = translationEngine,
        dubbingEngine = dubbingEngine,
        scope = viewModelScope
    )

    @OptIn(UnstableApi::class)
    val exoPlayer: ExoPlayer = run {
        val httpFactory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setUserAgent(StreamHeaderStore.DEFAULT_USER_AGENT)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(25_000)
        val upstreamFactory = DefaultDataSource.Factory(application, httpFactory)
        val resolvingFactory = ResolvingDataSource.Factory(upstreamFactory) { dataSpec ->
            val scheme = dataSpec.uri.scheme
            if (scheme.equals("http", ignoreCase = true) || scheme.equals("https", ignoreCase = true)) {
                val headers = StreamHeaderStore.getHeaders(dataSpec.uri.toString())
                dataSpec.withAdditionalHeaders(headers)
            } else {
                dataSpec
            }
        }
        val renderersFactory = androidx.media3.exoplayer.DefaultRenderersFactory(application)
            .setEnableDecoderFallback(true)
        ExoPlayer.Builder(application, renderersFactory)
            .setMediaSourceFactory(DefaultMediaSourceFactory(resolvingFactory))
            .build()
    }

    val preferences: StateFlow<AppPreferences> = preferencesRepo.preferences
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppPreferences())

    val videos: StateFlow<List<VideoItemEntity>> = videoRepo.allVideos
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val glossaryEntries: StateFlow<List<CustomGlossaryEntity>> = videoRepo.allGlossaryEntries
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val modelStates: StateFlow<Map<String, ModelDownloadState>> = downloadManager.states

    val pipelineStatus: StateFlow<PipelineStatus> = pipeline.status

    private val _browserLiveState = MutableStateFlow(BrowserLiveTranslationState())
    val browserLiveState: StateFlow<BrowserLiveTranslationState> = _browserLiveState.asStateFlow()
    private val browserTranslateMutex = Mutex()
    private val browserDubChannel = Channel<BrowserDubRequest>(
        capacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )

    private val _selectedVideo = MutableStateFlow<VideoItemEntity?>(null)
    val selectedVideo: StateFlow<VideoItemEntity?> = _selectedVideo.asStateFlow()

    private val _playbackPositionMs = MutableStateFlow(0L)
    val playbackPositionMs: StateFlow<Long> = _playbackPositionMs.asStateFlow()

    private val _playbackDurationMs = MutableStateFlow(0L)
    val playbackDurationMs: StateFlow<Long> = _playbackDurationMs.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _storageUsedBytes = MutableStateFlow(0L)
    val storageUsedBytes: StateFlow<Long> = _storageUsedBytes.asStateFlow()

    private val _exportState = MutableStateFlow(VideoExportState())
    val exportState: StateFlow<VideoExportState> = _exportState.asStateFlow()

    val totalRamGb: Int = computeTotalRamGb(application)

    val subtitles: StateFlow<List<SubtitleSegmentEntity>> = combine(
        _selectedVideo,
        preferences
    ) { video, prefs ->
        video?.id to prefs.targetLanguage.code
    }.flatMapLatest { (videoId, targetCode) ->
        if (videoId == null) flowOf(emptyList())
        else videoRepo.observeSubtitles(videoId, targetCode)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        viewModelScope.launch {
            downloadManager.refreshAllStatuses()
            _storageUsedBytes.value = downloadManager.getInstalledStorageBytes()
        }

        exoPlayer.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                _isPlaying.value = playing
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int
            ) {
                if (reason == Player.DISCONTINUITY_REASON_SEEK) {
                    val video = _selectedVideo.value ?: return
                    _playbackPositionMs.value = newPosition.positionMs
                    pipeline.onUserSeek(
                        video = video,
                        newPositionMs = newPosition.positionMs,
                        durationMs = exoPlayer.duration.coerceAtLeast(0L),
                        prefs = preferences.value
                    )
                }
            }
        })

        // Real-time playback synchronization & volume ducking loop
        viewModelScope.launch {
            var tickCount = 0
            while (isActive) {
                val video = _selectedVideo.value
                val prefs = preferences.value
                val ducking = pipeline.isDucking.value
                val targetVol = if (ducking && prefs.autoDucking) {
                    (prefs.originalVolume * 0.22f).coerceIn(0f, 1f)
                } else {
                    prefs.originalVolume
                }
                exoPlayer.volume = targetVol

                if (video != null) {
                    val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
                    val dur = exoPlayer.duration.coerceAtLeast(0L)
                    _playbackPositionMs.value = pos
                    _playbackDurationMs.value = dur
                    _isPlaying.value = exoPlayer.isPlaying

                    pipeline.onPlaybackTick(
                        video = video,
                        positionMs = pos,
                        durationMs = dur,
                        isPlaying = exoPlayer.isPlaying,
                        prefs = prefs,
                        segments = subtitles.value
                    )

                    tickCount++
                    if (tickCount % 12 == 0) {
                        videoRepo.updatePlaybackProgress(video.id, pos, dur)
                    }
                }
                delay(250L)
            }
        }

        // Observe in-browser audio capture state + prewarm Whisper & Piper voices when live starts
        viewModelScope.launch {
            combine(
                BrowserAudioCaptureBus.isCapturing,
                BrowserAudioCaptureBus.captureMode,
                BrowserAudioCaptureBus.lastError
            ) { capturing, mode, err ->
                Triple(capturing, mode, err)
            }.collect { (capturing, mode, err) ->
                val wasCapturing = _browserLiveState.value.isCapturing
                _browserLiveState.update {
                    it.copy(
                        isCapturing = capturing,
                        captureMode = mode,
                        errorMessage = err.orEmpty(),
                        isProcessing = if (!capturing) false else it.isProcessing
                    )
                }
                if (capturing && !wasCapturing) {
                    val prefs = preferences.value
                    launch(Dispatchers.Default) {
                        whisperAsr.prewarm(prefs.whisperTier, prefs.sourceLanguage)
                        dubbingEngine.prewarmVoices(prefs.targetLanguage)
                    }
                }
            }
        }

        // Dedicated non-blocking dubbing worker so ASR keeps transcribing the next sentence immediately
        viewModelScope.launch(Dispatchers.Default) {
            for (req in browserDubChannel) {
                if (!_browserLiveState.value.dubbingEnabled || !_browserLiveState.value.isCapturing) {
                    continue
                }
                val suppressMic = !req.isInternalCapture
                if (suppressMic) {
                    BrowserAudioCaptureBus.suppressCaptureForDubbing = true
                }
                try {
                    dubbingEngine.speakDubbed(
                        text = req.text,
                        targetLanguage = req.targetLanguage,
                        voiceGender = req.voiceGender,
                        volume = req.volume,
                        speed = req.speed.coerceAtLeast(1.10f),
                        onDuckingChanged = {},
                        useAccessibilityUsage = req.isInternalCapture
                    )
                    if (suppressMic) {
                        delay(120L)
                    }
                } finally {
                    if (suppressMic) {
                        BrowserAudioCaptureBus.suppressCaptureForDubbing = false
                    }
                }
            }
        }

        // Real-time Whisper + Offline Translate + Async Dubbing dispatch for Browser audio chunks
        viewModelScope.launch(Dispatchers.Default) {
            BrowserAudioCaptureBus.audioChunks.collect { chunk ->
                browserTranslateMutex.withLock {
                    processBrowserAudioChunk(chunk)
                }
            }
        }
    }

    private suspend fun processBrowserAudioChunk(chunk: CapturedSpeechChunk) {
        // Discard stale audio older than 4.5s so live YouTube translation never drifts behind
        if (System.currentTimeMillis() - chunk.capturedAtMs > 4500L) return

        val prefs = preferences.value
        if (whisperAsr.resolveInstalledSpec(prefs.whisperTier) == null) {
            _browserLiveState.update { it.copy(whisperMissing = true, isProcessing = false) }
            return
        }

        _browserLiveState.update { it.copy(whisperMissing = false, isProcessing = true, errorMessage = "") }
        try {
            val conditioned = SpeakerAudioAnalyzer.conditionSpeechForAsr(
                samples = chunk.samples,
                sampleRate = 16000,
                noiseSuppression = prefs.noiseSuppressionEnabled
            )
            val detectedGender = if (prefs.autoSpeakerGender) {
                SpeakerAudioAnalyzer.detectSpeakerGender(conditioned, 16000)
            } else {
                null
            }

            val asr = whisperAsr.transcribe(
                samples = conditioned,
                sampleRate = 16000,
                preferredTier = prefs.whisperTier,
                sourceLanguage = prefs.sourceLanguage
            )
            if (asr.text.isBlank()) {
                _browserLiveState.update { it.copy(isProcessing = false) }
                return
            }

            val detectedLang = prefs.sourceLanguage.toTargetLanguageOrNull()
                ?: translationEngine.detectLanguage(asr.text, asr.detectedLanguage)

            val translated = translationEngine.translate(
                text = asr.text,
                sourceLang = detectedLang,
                targetLang = prefs.targetLanguage,
                rawUnfilteredMode = prefs.rawUnfilteredMode,
                wifiOnly = prefs.wifiOnlyDownloads
            )

            _browserLiveState.update {
                it.copy(
                    isProcessing = false,
                    originalText = asr.text,
                    translatedText = translated,
                    detectedLangCode = detectedLang.code,
                    detectedSpeakerGender = detectedGender
                )
            }

            if (_browserLiveState.value.dubbingEnabled && translated.isNotBlank()) {
                val effectiveGender = if (prefs.autoSpeakerGender && detectedGender != null) {
                    detectedGender
                } else {
                    prefs.voiceGender
                }
                browserDubChannel.trySend(
                    BrowserDubRequest(
                        text = translated,
                        targetLanguage = prefs.targetLanguage,
                        voiceGender = effectiveGender,
                        volume = prefs.dubbingVolume,
                        speed = prefs.dubbingSpeed,
                        isInternalCapture = (_browserLiveState.value.captureMode == CaptureAudioMode.INTERNAL_PLAYBACK)
                    )
                )
            }
        } catch (e: Exception) {
            _browserLiveState.update {
                it.copy(isProcessing = false, errorMessage = e.message ?: "Live translation error")
            }
        }
    }

    fun setBrowserDubbingEnabled(enabled: Boolean) {
        _browserLiveState.update { it.copy(dubbingEnabled = enabled) }
        if (enabled) {
            val prefs = preferences.value
            viewModelScope.launch(Dispatchers.Default) {
                dubbingEngine.prewarmVoices(prefs.targetLanguage)
            }
        } else {
            BrowserAudioCaptureBus.suppressCaptureForDubbing = false
            while (browserDubChannel.tryReceive().isSuccess) { /* drain queued requests */ }
            dubbingEngine.stopSpeaking()
        }
    }

    fun startBrowserMicFallback() {
        BrowserAudioCaptureBus.startMicCapture()
    }

    fun stopBrowserLiveTranslation() {
        BrowserAudioCaptureBus.suppressCaptureForDubbing = false
        BrowserAudioCaptureBus.stopAll(getApplication())
        dubbingEngine.stopSpeaking()
        _browserLiveState.update {
            it.copy(
                isCapturing = false,
                isProcessing = false,
                originalText = "",
                translatedText = ""
            )
        }
    }

    fun isWhisperReady(): Boolean =
        ModelCatalog.whisperModels.any { modelStates.value[it.id]?.isInstalled == true }

    fun openLocalVideo(uri: Uri) {
        viewModelScope.launch {
            val title = resolveDisplayName(uri) ?: "Local Video"
            val prefs = preferences.value
            val item = videoRepo.addOrOpenVideo(
                title = title,
                uriString = uri.toString(),
                isRemoteUrl = false,
                sourceLangCode = prefs.sourceLanguage.code,
                targetLangCode = prefs.targetLanguage.code
            )
            loadVideoInPlayer(item)
        }
    }

    fun openOnlineUrl(url: String, customTitle: String) {
        viewModelScope.launch {
            val cleanUrl = url.trim()
            val derivedTitle = customTitle.trim().ifEmpty {
                Uri.parse(cleanUrl).lastPathSegment?.take(40) ?: "Online Stream"
            }
            val prefs = preferences.value
            val item = videoRepo.addOrOpenVideo(
                title = derivedTitle,
                uriString = cleanUrl,
                isRemoteUrl = true,
                sourceLangCode = prefs.sourceLanguage.code,
                targetLangCode = prefs.targetLanguage.code
            )
            loadVideoInPlayer(item)
        }
    }

    fun openBrowserVideo(url: String, customTitle: String, headers: Map<String, String>) {
        StreamHeaderStore.putHeaders(url.trim(), headers)
        openOnlineUrl(url, customTitle)
    }

    fun selectVideo(video: VideoItemEntity) {
        viewModelScope.launch {
            loadVideoInPlayer(video)
        }
    }

    private suspend fun loadVideoInPlayer(video: VideoItemEntity) {
        _selectedVideo.value = video
        val targetCode = preferences.value.targetLanguage.code
        val existing = videoRepo.getSubtitlesOnce(video.id, targetCode)
        pipeline.resetForVideo(video.id, targetCode, existing)

        exoPlayer.stop()
        exoPlayer.clearMediaItems()
        val mediaItem = MediaItem.fromUri(Uri.parse(video.uriString))
        exoPlayer.setMediaItem(mediaItem)
        exoPlayer.prepare()
        if (video.lastPositionMs > 2000L) {
            exoPlayer.seekTo(video.lastPositionMs)
        }
        exoPlayer.playWhenReady = true
    }

    fun seekTo(positionMs: Long) {
        exoPlayer.seekTo(positionMs.coerceAtLeast(0L))
        val video = _selectedVideo.value ?: return
        pipeline.onUserSeek(
            video = video,
            newPositionMs = positionMs,
            durationMs = exoPlayer.duration.coerceAtLeast(0L),
            prefs = preferences.value
        )
    }

    fun deleteVideo(videoId: Long) {
        viewModelScope.launch {
            if (_selectedVideo.value?.id == videoId) {
                exoPlayer.stop()
                exoPlayer.clearMediaItems()
                pipeline.stopAll()
                _selectedVideo.value = null
            }
            videoRepo.deleteVideo(videoId)
        }
    }

    fun toggleLiveMode(enabled: Boolean) = pipeline.toggleLiveMode(enabled)

    fun startFullPreTranslation() {
        val video = _selectedVideo.value ?: return
        val dur = exoPlayer.duration.coerceAtLeast(0L)
        if (dur > 0L) {
            pipeline.startFullVideoBatch(video, dur, preferences.value)
        }
    }

    fun cancelFullPreTranslation() = pipeline.cancelBatch()

    fun buildSrtContent(): String =
        SrtExporter.toSrtString(
            segments = subtitles.value,
            includeOriginal = preferences.value.subtitleStyle.showBilingual
        )

    fun exportVideo(outputUri: Uri, mode: VideoExportMode) {
        val video = _selectedVideo.value ?: return
        if (_exportState.value.isExporting) return
        val activeSubs = subtitles.value.filter { it.translatedText.isNotBlank() || it.originalText.isNotBlank() }
        if (activeSubs.isEmpty()) {
            _exportState.value = VideoExportState(error = "NO_SUBTITLES_TO_EXPORT")
            return
        }

        val prefs = preferences.value
        val dur = exoPlayer.duration.coerceAtLeast(video.durationMs).coerceAtLeast(0L)
        viewModelScope.launch {
            _exportState.value = VideoExportState(
                isExporting = true,
                progress = 0.02f,
                statusDetail = "..."
            )
            val result = videoExportEngine.exportVideo(
                video = video,
                segments = activeSubs,
                durationMs = dur,
                prefs = prefs,
                mode = mode,
                outputUri = outputUri
            ) { prog, detail ->
                _exportState.update {
                    it.copy(isExporting = true, progress = prog, statusDetail = detail)
                }
            }
            if (result.isSuccess) {
                _exportState.value = VideoExportState(
                    isExporting = false,
                    progress = 1f,
                    completedMode = mode
                )
            } else {
                _exportState.value = VideoExportState(
                    isExporting = false,
                    progress = 0f,
                    error = result.exceptionOrNull()?.message ?: "EXPORT_FAILED"
                )
            }
        }
    }

    fun clearExportStatus() {
        _exportState.update { it.copy(error = null, completedMode = null) }
    }

    fun swapLanguages() {
        val prefs = preferences.value
        val curSrcAsTarget = prefs.sourceLanguage.toTargetLanguageOrNull() ?: return
        val curTargetAsSource = SourceLanguage.fromCode(prefs.targetLanguage.code)
        viewModelScope.launch {
            preferencesRepo.setSourceLanguage(curTargetAsSource)
            preferencesRepo.setTargetLanguage(curSrcAsTarget)
            _selectedVideo.value?.let {
                videoRepo.updateVideoLanguages(it.id, curTargetAsSource.code, curSrcAsTarget.code)
                val existing = videoRepo.getSubtitlesOnce(it.id, curSrcAsTarget.code)
                pipeline.resetForVideo(it.id, curSrcAsTarget.code, existing)
            }
        }
    }

    fun setUiLanguage(lang: AppUiLanguage) {
        viewModelScope.launch { preferencesRepo.setUiLanguage(lang) }
    }

    fun setSourceLanguage(lang: SourceLanguage) {
        viewModelScope.launch {
            preferencesRepo.setSourceLanguage(lang)
            _selectedVideo.value?.let {
                videoRepo.updateVideoLanguages(it.id, lang.code, preferences.value.targetLanguage.code)
                pipeline.resetForVideo(
                    it.id,
                    preferences.value.targetLanguage.code,
                    subtitles.value
                )
            }
        }
    }

    fun setTargetLanguage(lang: TargetLanguage) {
        viewModelScope.launch {
            preferencesRepo.setTargetLanguage(lang)
            _selectedVideo.value?.let {
                videoRepo.updateVideoLanguages(it.id, preferences.value.sourceLanguage.code, lang.code)
                val existing = videoRepo.getSubtitlesOnce(it.id, lang.code)
                pipeline.resetForVideo(it.id, lang.code, existing)
            }
        }
    }

    fun setVoiceGender(gender: VoiceGender) {
        viewModelScope.launch { preferencesRepo.setVoiceGender(gender) }
    }

    fun setAutoSpeakerGender(enabled: Boolean) {
        viewModelScope.launch { preferencesRepo.setAutoSpeakerGender(enabled) }
    }

    fun setNoiseSuppressionEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesRepo.setNoiseSuppressionEnabled(enabled) }
    }

    fun setWhisperTier(tier: WhisperTier) {
        viewModelScope.launch { preferencesRepo.setWhisperTier(tier) }
    }

    fun setOriginalVolume(vol: Float) {
        viewModelScope.launch { preferencesRepo.setOriginalVolume(vol) }
    }

    fun setDubbingVolume(vol: Float) {
        viewModelScope.launch { preferencesRepo.setDubbingVolume(vol) }
    }

    fun setDubbingEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepo.setDubbingEnabled(enabled)
            if (!enabled) dubbingEngine.stopSpeaking()
        }
    }

    fun setAutoDucking(enabled: Boolean) {
        viewModelScope.launch { preferencesRepo.setAutoDucking(enabled) }
    }

    fun setDubbingSpeed(speed: Float) {
        viewModelScope.launch { preferencesRepo.setDubbingSpeed(speed) }
    }

    fun setRawUnfilteredMode(enabled: Boolean) {
        viewModelScope.launch { preferencesRepo.setRawUnfilteredMode(enabled) }
    }

    fun setWifiOnlyDownloads(enabled: Boolean) {
        viewModelScope.launch { preferencesRepo.setWifiOnlyDownloads(enabled) }
    }

    fun setSubtitleStyle(style: SubtitleStyle) {
        viewModelScope.launch { preferencesRepo.setSubtitleStyle(style) }
    }

    fun downloadModel(spec: AiModelSpec) {
        viewModelScope.launch {
            downloadManager.downloadModel(spec, preferences.value.wifiOnlyDownloads)
            _storageUsedBytes.value = downloadManager.getInstalledStorageBytes()
            val tier = spec.whisperTier
            if (tier != null && downloadManager.isArchiveModelInstalled(spec)) {
                preferencesRepo.setWhisperTier(tier)
            }
        }
    }

    fun cancelDownload(modelId: String) {
        downloadManager.cancelDownload(modelId)
    }

    fun deleteModel(spec: AiModelSpec) {
        viewModelScope.launch {
            downloadManager.deleteModel(spec)
            _storageUsedBytes.value = downloadManager.getInstalledStorageBytes()
        }
    }

    fun testVoice(language: TargetLanguage, gender: VoiceGender, sampleText: String) {
        viewModelScope.launch(Dispatchers.Default) {
            dubbingEngine.speakDubbed(
                text = sampleText,
                targetLanguage = language,
                voiceGender = gender,
                volume = preferences.value.dubbingVolume,
                speed = preferences.value.dubbingSpeed,
                onDuckingChanged = {}
            )
        }
    }

    fun addGlossaryEntry(
        sourceTerm: String,
        targetTranslation: String,
        sourceLang: TargetLanguage,
        targetLang: TargetLanguage
    ) {
        if (sourceTerm.isBlank() || targetTranslation.isBlank()) return
        viewModelScope.launch {
            videoRepo.addGlossaryEntry(sourceTerm, targetTranslation, sourceLang.code, targetLang.code)
        }
    }

    fun deleteGlossaryEntry(id: Long) {
        viewModelScope.launch { videoRepo.deleteGlossaryEntry(id) }
    }

    private fun resolveDisplayName(uri: Uri): String? {
        val context = getApplication<Application>()
        if (uri.scheme == "content") {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) return cursor.getString(idx)
                    }
                }
        }
        return uri.lastPathSegment
    }

    private fun computeTotalRamGb(context: Context): Int {
        return try {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val info = ActivityManager.MemoryInfo()
            am.getMemoryInfo(info)
            ((info.totalMem / (1024L * 1024L * 1024L)) + 1).toInt()
        } catch (_: Exception) {
            4
        }
    }

    override fun onCleared() {
        super.onCleared()
        pipeline.stopAll()
        exoPlayer.release()
        translationEngine.close()
        viewModelScope.launch {
            whisperAsr.release()
            dubbingEngine.release()
        }
    }
}
