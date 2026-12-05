package com.example.engine

import android.util.Log
import com.example.model.AiModelSpec
import com.example.model.ModelCatalog
import com.example.model.SourceLanguage
import com.example.model.TargetLanguage
import com.example.model.WhisperTier
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineWhisperModelConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class AsrTranscriptionResult(
    val text: String,
    val detectedLanguage: TargetLanguage?
)

class WhisperAsrEngine(
    private val downloadManager: ModelDownloadManager
) {
    private val mutex = Mutex()
    private var recognizer: OfflineRecognizer? = null
    private var loadedModelId: String? = null
    private var loadedLangCode: String? = null

    fun resolveInstalledSpec(preferredTier: WhisperTier): AiModelSpec? {
        val preferred = ModelCatalog.whisperModels.firstOrNull { it.whisperTier == preferredTier }
        if (preferred != null && downloadManager.isArchiveModelInstalled(preferred)) {
            return preferred
        }
        return ModelCatalog.whisperModels.firstOrNull { downloadManager.isArchiveModelInstalled(it) }
    }

    suspend fun transcribe(
        samples: FloatArray,
        sampleRate: Int,
        preferredTier: WhisperTier,
        sourceLanguage: SourceLanguage
    ): AsrTranscriptionResult = withContext(Dispatchers.Default) {
        if (samples.isEmpty()) return@withContext AsrTranscriptionResult("", null)

        val spec = resolveInstalledSpec(preferredTier)
            ?: throw IllegalStateException("No Whisper offline model installed")

        val langArg = if (sourceLanguage.isAuto) "" else sourceLanguage.code

        mutex.withLock {
            ensureLoaded(spec, langArg)
            val rec = recognizer ?: return@withContext AsrTranscriptionResult("", null)
            val stream = rec.createStream()
            try {
                stream.acceptWaveform(samples, sampleRate)
                rec.decode(stream)
                val result = rec.getResult(stream)
                val rawText = cleanWhisperArtifacts(result.text)
                val detected = TargetLanguage.fromCode(result.lang)
                AsrTranscriptionResult(
                    text = rawText,
                    detectedLanguage = detected ?: sourceLanguage.toTargetLanguageOrNull()
                )
            } finally {
                stream.release()
            }
        }
    }

    private fun ensureLoaded(spec: AiModelSpec, langCode: String) {
        if (recognizer != null && loadedModelId == spec.id && loadedLangCode == langCode) {
            return
        }
        recognizer?.release()
        recognizer = null

        val encoderFile = downloadManager.resolveFileInModel(spec, spec.requiredFiles[0])
            ?: throw IllegalStateException("Whisper encoder missing for ${spec.id}")
        val decoderFile = downloadManager.resolveFileInModel(spec, spec.requiredFiles[1])
            ?: throw IllegalStateException("Whisper decoder missing for ${spec.id}")
        val tokensFile = downloadManager.resolveFileInModel(spec, spec.requiredFiles[2])
            ?: throw IllegalStateException("Whisper tokens missing for ${spec.id}")

        val cores = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)

        val whisperConfig = OfflineWhisperModelConfig(
            encoder = encoderFile.absolutePath,
            decoder = decoderFile.absolutePath,
            language = langCode,
            task = "transcribe",
            tailPaddings = 800
        )

        val modelConfig = OfflineModelConfig(
            whisper = whisperConfig,
            tokens = tokensFile.absolutePath,
            modelType = "whisper",
            numThreads = cores,
            debug = false,
            provider = "cpu"
        )

        val recognizerConfig = OfflineRecognizerConfig(
            modelConfig = modelConfig
        )

        Log.i("WhisperAsrEngine", "Loading ${spec.id} (lang='${langCode.ifEmpty { "auto" }}', threads=$cores)")
        recognizer = OfflineRecognizer(assetManager = null, config = recognizerConfig)
        loadedModelId = spec.id
        loadedLangCode = langCode
    }

    private fun cleanWhisperArtifacts(text: String): String {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return ""
        val lower = trimmed.lowercase()
        if (lower == "[blank_audio]" || lower == "(music)" || lower == "[music]" || lower == "...") {
            return ""
        }
        return trimmed
    }

    suspend fun release() {
        mutex.withLock {
            recognizer?.release()
            recognizer = null
            loadedModelId = null
            loadedLangCode = null
        }
    }
}
