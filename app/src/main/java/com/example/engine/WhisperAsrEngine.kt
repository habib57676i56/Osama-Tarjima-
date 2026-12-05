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

        val cores = Runtime.getRuntime().availableProcessors().coerceIn(2, 8)

        val whisperConfig = OfflineWhisperModelConfig(
            encoder = encoderFile.absolutePath,
            decoder = decoderFile.absolutePath,
            language = langCode,
            task = "transcribe",
            tailPaddings = 1200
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
        private val BRACKETED_TAG_REGEX = Regex("""(\[[^\]]{1,48}\]|\([^)]{1,48}\)|\*[^*]{1,32}\*|♪[^♪]*♪|♫[^♫]*♫)""")
        private val PUNCT_TRIM_REGEX = Regex("""^[\p{Punct}،؛؟…\s]+|[\p{Punct}،؛؟…\s]+$""")
        private val HALLUCINATION_PHRASES = listOf(
            "subtitles by",
            "amara.org",
            "thanks for watching",
            "thank you for watching",
            "please subscribe",
            "subscribe to",
            "like and subscribe",
            "ashkurukum",
            "اشتركوا في القناة",
            "اشترك في القناة",
            "شكراً للمشاهدة",
            "شكرا للمشاهدة",
            "ترجمة نانسي",
            "لا تنسى الاشتراك",
            "редактор субтитров",
            "субтитры делал",
            "подписывайтесь на канал",
            "спасибо за просмотр",
            "izlediğiniz için teşekkür",
            "abone olmayı unutmayın"
        )

        fun cleanTranscriptionArtifacts(text: String): String {
            var cleaned = text.replace(BRACKETED_TAG_REGEX, " ")
                .replace(Regex("""\s+"""), " ")
                .trim()
            if (cleaned.isEmpty() || cleaned == "..." || cleaned == "…" || cleaned == "." || cleaned == "-") {
                return ""
            }
            val lower = cleaned.lowercase()
            if (HALLUCINATION_PHRASES.any { lower.contains(it) }) {
                return ""
            }

            // Collapse runaway Whisper word loops (same word repeated 3+ times consecutively)
            val words = cleaned.split(' ').filter { it.isNotBlank() }
            if (words.size >= 3) {
                val deduped = ArrayList<String>(words.size)
                var repeatCount = 1
                for (i in words.indices) {
                    val normCur = normalizeToken(words[i])
                    val normPrev = if (i > 0) normalizeToken(words[i - 1]) else ""
                    if (i > 0 && normCur.isNotEmpty() && normCur == normPrev) {
                        repeatCount++
                        if (repeatCount <= 2) deduped.add(words[i])
                    } else {
                        repeatCount = 1
                        deduped.add(words[i])
                    }
                }
                cleaned = deduped.joinToString(" ").trim()
            }

            // Collapse repeated 2-word phantom loops ("thank you thank you thank you")
            val words2 = cleaned.split(' ').filter { it.isNotBlank() }
            if (words2.size >= 6) {
                val collapsed = ArrayList<String>(words2.size)
                var i = 0
                while (i < words2.size) {
                    if (i + 3 < words2.size &&
                        normalizeToken(words2[i]) == normalizeToken(words2[i + 2]) &&
                        normalizeToken(words2[i + 1]) == normalizeToken(words2[i + 3])
                    ) {
                        collapsed.add(words2[i])
                        collapsed.add(words2[i + 1])
                        i += 4
                        while (i + 1 < words2.size &&
                            normalizeToken(words2[i]) == normalizeToken(words2[i - 2]) &&
                            normalizeToken(words2[i + 1]) == normalizeToken(words2[i - 1])
                        ) {
                            i += 2
                        }
                    } else {
                        collapsed.add(words2[i])
                        i++
                    }
                }
                cleaned = collapsed.joinToString(" ").trim()
            }

            return cleaned
        }

        /**
         * Trims duplicate boundary words when adjacent ASR windows overlap by ~350 ms.
         */
        fun trimOverlapWithPrevious(previousText: String, currentText: String): String {
            val prevWords = previousText.trim().split(Regex("""\s+""")).filter { it.isNotBlank() }
            val currWords = currentText.trim().split(Regex("""\s+""")).filter { it.isNotBlank() }
            if (prevWords.isEmpty() || currWords.isEmpty()) return currentText.trim()

            val maxCheck = minOf(5, prevWords.size, currWords.size)
            for (overlap in maxCheck downTo 1) {
                var allMatch = true
                for (k in 0 until overlap) {
                    val pNorm = normalizeToken(prevWords[prevWords.size - overlap + k])
                    val cNorm = normalizeToken(currWords[k])
                    if (pNorm.isEmpty() || pNorm != cNorm) {
                        allMatch = false
                        break
                    }
                }
                if (allMatch) {
                    if (overlap >= currWords.size) return ""
                    return currWords.drop(overlap).joinToString(" ").trim()
                }
            }
            return currentText.trim()
        }

        private fun normalizeToken(token: String): String =
            token.replace(PUNCT_TRIM_REGEX, "").lowercase()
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
