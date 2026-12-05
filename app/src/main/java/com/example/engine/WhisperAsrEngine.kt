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
        return ModelCatalog.whisperModels.asReversed().firstOrNull { downloadManager.isArchiveModelInstalled(it) }
    }

    suspend fun prewarm(
        preferredTier: WhisperTier,
        sourceLanguage: SourceLanguage
    ) = withContext(Dispatchers.Default) {
        val spec = resolveInstalledSpec(preferredTier) ?: return@withContext
        val langArg = if (sourceLanguage.isAuto) "" else sourceLanguage.code
        mutex.withLock {
            runCatching { ensureLoaded(spec, langArg) }
        }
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

        val cores = Runtime.getRuntime().availableProcessors().coerceIn(2, 6)

        val whisperConfig = OfflineWhisperModelConfig(
            encoder = encoderFile.absolutePath,
            decoder = decoderFile.absolutePath,
            language = langCode,
            task = "transcribe",
            tailPaddings = 1000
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

    internal fun cleanWhisperArtifacts(text: String): String {
        return cleanTranscriptionArtifacts(text)
    }

    companion object {
        private val BRACKETED_TAG_REGEX = Regex("""(\[[^\]]{1,40}\]|\([^)]{1,40}\)|♪[^♪]*♪)""")
        private val HALLUCINATION_PHRASES = listOf(
            "subtitles by",
            "amara.org",
            "thanks for watching",
            "thank you for watching",
            "subscribe to",
            "اشتركوا في القناة",
            "اشترك في القناة",
            "شكراً للمشاهدة",
            "ترجمة نانسي",
            "редактор субтитров",
            "подписывайтесь на канал"
        )

        fun cleanTranscriptionArtifacts(text: String): String {
            var cleaned = text.replace(BRACKETED_TAG_REGEX, " ")
                .replace(Regex("""\s+"""), " ")
                .trim()
            if (cleaned.isEmpty() || cleaned == "..." || cleaned == "…" || cleaned == ".") return ""
            val lower = cleaned.lowercase()
            if (HALLUCINATION_PHRASES.any { lower.contains(it) }) {
                return ""
            }
            // Collapse runaway Whisper loops (same word repeated 4+ times consecutively)
            val words = cleaned.split(' ')
            if (words.size >= 4) {
                val deduped = ArrayList<String>(words.size)
                var repeatCount = 1
                for (i in words.indices) {
                    if (i > 0 && words[i].equals(words[i - 1], ignoreCase = true)) {
                        repeatCount++
                        if (repeatCount <= 2) deduped.add(words[i])
                    } else {
                        repeatCount = 1
                        deduped.add(words[i])
                    }
                }
                cleaned = deduped.joinToString(" ").trim()
            }
            return cleaned
        }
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
