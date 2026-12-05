package com.example.engine

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.example.model.AiModelSpec
import com.example.model.ModelCatalog
import com.example.model.TargetLanguage
import com.example.model.VoiceGender
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.resume

data class SynthesizedSpeech(
    val samples: FloatArray,
    val sampleRate: Int
)

class OfflineDubbingEngine(
    private val context: Context,
    private val downloadManager: ModelDownloadManager
) {
    private val piperMutex = Mutex()
    private val piperPool = LinkedHashMap<String, OfflineTts>(4, 0.75f, true)

    @Volatile
    private var activeAudioTrack: AudioTrack? = null

    private var systemTts: TextToSpeech? = null
    private var systemTtsReady = false
    private val systemTtsMutex = Mutex()

    fun isPiperInstalled(language: TargetLanguage, gender: VoiceGender): Boolean {
        if (downloadManager.resolveEspeakDataDir() == null) return false
        return ModelCatalog.findBestInstalledPiperVoice(language, gender) {
            downloadManager.isArchiveModelInstalled(it)
        } != null
    }

    suspend fun prewarmVoices(language: TargetLanguage) = withContext(Dispatchers.Default) {
        if (downloadManager.resolveEspeakDataDir() == null) return@withContext
        val maleSpec = ModelCatalog.findBestInstalledPiperVoice(language, VoiceGender.MALE) {
            downloadManager.isArchiveModelInstalled(it)
        }
        val femaleSpec = ModelCatalog.findBestInstalledPiperVoice(language, VoiceGender.FEMALE) {
            downloadManager.isArchiveModelInstalled(it)
        }
        piperMutex.withLock {
            maleSpec?.let { runCatching { getOrLoadPiper(it) } }
            if (femaleSpec != null && femaleSpec.id != maleSpec?.id) {
                runCatching { getOrLoadPiper(femaleSpec) }
            }
        }
    }

    suspend fun speakDubbed(
        text: String,
        targetLanguage: TargetLanguage,
        voiceGender: VoiceGender,
        volume: Float,
        speed: Float,
        onDuckingChanged: (Boolean) -> Unit,
        useAccessibilityUsage: Boolean = false,
        maxWindowMs: Long = 0L
    ) {
        val cleaned = text.trim()
        if (cleaned.isEmpty() || volume <= 0.01f) return

        // Prefer best installed neural Piper VITS voice (including Arabic Female SA_dii-high & HD voices)
        val espeakReady = downloadManager.resolveEspeakDataDir() != null
        val spec = if (espeakReady) {
            ModelCatalog.findBestInstalledPiperVoice(targetLanguage, voiceGender) {
                downloadManager.isArchiveModelInstalled(it)
            }
        } else {
            null
        }

        if (spec != null) {
            val played = speakWithPiper(
                spec = spec,
                text = cleaned,
                volume = volume,
                speed = speed,
                onDuckingChanged = onDuckingChanged,
                useAccessibilityUsage = useAccessibilityUsage,
                maxWindowMs = maxWindowMs
            )
            if (played) return
        }

        // Seamless offline fallback to Android system TextToSpeech when neural voice isn't downloaded
        speakWithSystemTts(
            text = cleaned,
            language = targetLanguage,
            gender = voiceGender,
            volume = volume,
            speed = speed,
            onDuckingChanged = onDuckingChanged,
            useAccessibilityUsage = useAccessibilityUsage
        )
    }

    /**
     * Generates clean mono Float PCM speech for offline video dubbing export.
     * Automatically adapts speech speed if [maxWindowMs] > 0 so dialogue fits naturally in its slot.
     */
    suspend fun synthesizeSegmentPcm(
        text: String,
        targetLanguage: TargetLanguage,
        voiceGender: VoiceGender,
        speed: Float,
        maxWindowMs: Long = 0L
    ): SynthesizedSpeech? = withContext(Dispatchers.Default) {
        val cleaned = text.trim()
        if (cleaned.isEmpty()) return@withContext null

        val espeakReady = downloadManager.resolveEspeakDataDir() != null
        val spec = if (espeakReady) {
            ModelCatalog.findBestInstalledPiperVoice(targetLanguage, voiceGender) {
                downloadManager.isArchiveModelInstalled(it)
            }
        } else {
            null
        }

        if (spec != null) {
            val synth = runCatching {
                generatePiperAdaptive(spec, cleaned, speed, maxWindowMs)
            }.getOrNull()
            if (synth != null && synth.samples.isNotEmpty()) {
                return@withContext synth
            }
        }

        synthesizeWithSystemTtsToPcm(cleaned, targetLanguage, voiceGender, speed)
    }

    private suspend fun speakWithPiper(
        spec: AiModelSpec,
        text: String,
        volume: Float,
        speed: Float,
        onDuckingChanged: (Boolean) -> Unit,
        useAccessibilityUsage: Boolean,
        maxWindowMs: Long
    ): Boolean = withContext(Dispatchers.Default) {
        try {
            val synth = generatePiperAdaptive(spec, text, speed, maxWindowMs) ?: return@withContext false
            if (synth.samples.isEmpty()) return@withContext false

            onDuckingChanged(true)
            playFloatPcm(synth.samples, synth.sampleRate, volume, useAccessibilityUsage)
            true
        } catch (e: Exception) {
            Log.e("OfflineDubbingEngine", "Piper TTS failed for ${spec.id}", e)
            false
        } finally {
            onDuckingChanged(false)
        }
    }

    private suspend fun generatePiperAdaptive(
        spec: AiModelSpec,
        text: String,
        baseSpeed: Float,
        maxWindowMs: Long
    ): SynthesizedSpeech? = piperMutex.withLock {
        val engine = getOrLoadPiper(spec) ?: return@withLock null
        val safeBase = baseSpeed.coerceIn(0.75f, 1.55f)
        var generated = engine.generate(text = text, sid = 0, speed = safeBase)
        if (generated.samples.isEmpty()) return@withLock null

        if (maxWindowMs > 1200L) {
            val actualMs = (generated.samples.size.toDouble() / generated.sampleRate.toDouble()) * 1000.0
            val budgetMs = maxWindowMs * 0.94
            if (actualMs > budgetMs) {
                val neededSpeed = computeAdaptiveSpeed(safeBase, actualMs.toLong(), maxWindowMs)
                if (neededSpeed > safeBase + 0.06f) {
                    val refit = engine.generate(text = text, sid = 0, speed = neededSpeed)
                    if (refit.samples.isNotEmpty()) {
                        generated = refit
                    }
                }
            }
        }

        SynthesizedSpeech(
            samples = applyFadeEnvelope(generated.samples, generated.sampleRate),
            sampleRate = generated.sampleRate
        )
    }

    private fun getOrLoadPiper(spec: AiModelSpec): OfflineTts? {
        piperPool[spec.id]?.let { return it }

        // Evict oldest model only if more than 3 voices are simultaneously cached in memory
        if (piperPool.size >= 3) {
            val eldestKey = piperPool.entries.firstOrNull()?.key
            if (eldestKey != null) {
                runCatching { piperPool.remove(eldestKey)?.release() }
            }
        }

        val onnxFile = downloadManager.resolveFileInModel(spec, spec.requiredFiles[0])
            ?: throw IllegalStateException("Piper onnx file missing for ${spec.id}")
        val tokensFile = downloadManager.resolveFileInModel(spec, spec.requiredFiles[1])
            ?: throw IllegalStateException("Piper tokens missing for ${spec.id}")
        val espeakDir = downloadManager.resolveEspeakDataDir()
            ?: throw IllegalStateException("espeak-ng-data missing")

        val vitsConfig = OfflineTtsVitsModelConfig(
            model = onnxFile.absolutePath,
            lexicon = "",
            tokens = tokensFile.absolutePath,
            dataDir = espeakDir.absolutePath
        )

        val modelConfig = OfflineTtsModelConfig(
            vits = vitsConfig,
            numThreads = 2,
            debug = false,
            provider = "cpu"
        )

        val ttsConfig = OfflineTtsConfig(
            model = modelConfig,
            maxNumSentences = 1
        )

        val engine = OfflineTts(assetManager = null, config = ttsConfig)
        piperPool[spec.id] = engine
        Log.i("OfflineDubbingEngine", "Loaded & cached Piper TTS: ${spec.id} (pool=${piperPool.size})")
        return engine
    }

    private fun playFloatPcm(
        samples: FloatArray,
        sampleRate: Int,
        volume: Float,
        useAccessibilityUsage: Boolean
    ) {
        stopAudioTrack()
        val byteLen = samples.size * 4
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_FLOAT
        ).coerceAtLeast(4096)

        val audioUsage = if (useAccessibilityUsage) {
            AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY
        } else {
            AudioAttributes.USAGE_MEDIA
        }

        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(audioUsage)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(maxOf(minBuf, byteLen))
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()

        activeAudioTrack = track
        track.setVolume(volume.coerceIn(0f, 1f))
        track.write(samples, 0, samples.size, AudioTrack.WRITE_BLOCKING)
        track.play()

        // Wait while playing so sequential subtitle dubbing does not overlap itself
        val expectedDurationMs = ((samples.size.toDouble() / sampleRate.toDouble()) * 1000.0).toLong()
        val deadline = System.currentTimeMillis() + expectedDurationMs + 250L
        while (System.currentTimeMillis() < deadline && activeAudioTrack === track) {
            if (track.playbackHeadPosition >= samples.size) break
            try {
                Thread.sleep(40)
            } catch (_: InterruptedException) {
                break
            }
        }
        try {
            track.stop()
            track.release()
        } catch (_: Exception) {
        }
        if (activeAudioTrack === track) {
            activeAudioTrack = null
        }
    }

    private suspend fun ensureSystemTtsInitialized(): Boolean = systemTtsMutex.withLock {
        if (systemTts != null && systemTtsReady) return true
        return suspendCancellableCoroutine { cont ->
            systemTts = TextToSpeech(context.applicationContext) { status ->
                systemTtsReady = (status == TextToSpeech.SUCCESS)
                if (cont.isActive) cont.resume(systemTtsReady)
            }
        }
    }

    private suspend fun speakWithSystemTts(
        text: String,
        language: TargetLanguage,
        gender: VoiceGender,
        volume: Float,
        speed: Float,
        onDuckingChanged: (Boolean) -> Unit,
        useAccessibilityUsage: Boolean
    ) {
        if (!ensureSystemTtsInitialized()) return
        val tts = systemTts ?: return

        runCatching {
            tts.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(
                        if (useAccessibilityUsage) AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY
                        else AudioAttributes.USAGE_MEDIA
                    )
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
        }

        val locale = when (language) {
            TargetLanguage.ARABIC -> Locale("ar")
            TargetLanguage.ENGLISH -> Locale.US
            TargetLanguage.RUSSIAN -> Locale("ru", "RU")
            TargetLanguage.TURKISH -> Locale("tr", "TR")
        }
        tts.language = locale
        tts.setSpeechRate(speed.coerceIn(0.75f, 1.65f))

        // Select gender-matched voice if available on device; otherwise adjust pitch subtly
        var matchedVoice = false
        try {
            val voices = tts.voices?.filter { it.locale.language == locale.language }.orEmpty()
            val chosen = voices.firstOrNull { v ->
                if (gender == VoiceGender.FEMALE) {
                    v.name.contains("female", ignoreCase = true) || v.name.contains("-f-", ignoreCase = true)
                } else {
                    v.name.contains("male", ignoreCase = true) || v.name.contains("-m-", ignoreCase = true)
                }
            }
            if (chosen != null) {
                tts.voice = chosen
                matchedVoice = true
            }
        } catch (_: Exception) {
        }
        tts.setPitch(
            when {
                matchedVoice -> 1.0f
                gender == VoiceGender.FEMALE -> 1.18f
                else -> 0.88f
            }
        )

        val utteranceId = UUID.randomUUID().toString()
        val params = Bundle().apply {
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, volume.coerceIn(0f, 1f))
        }

        onDuckingChanged(true)
        try {
            suspendCancellableCoroutine<Unit> { cont ->
                tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String?) {}
                    override fun onDone(id: String?) {
                        if (id == utteranceId && cont.isActive) cont.resume(Unit)
                    }
                    @Deprecated("Deprecated in Java")
                    override fun onError(id: String?) {
                        if (id == utteranceId && cont.isActive) cont.resume(Unit)
                    }
                    override fun onError(id: String?, errorCode: Int) {
                        if (id == utteranceId && cont.isActive) cont.resume(Unit)
                    }
                })
                tts.speak(text, TextToSpeech.QUEUE_FLUSH, params, utteranceId)
            }
        } finally {
            onDuckingChanged(false)
        }
    }

    fun stopSpeaking() {
        stopAudioTrack()
        try {
            systemTts?.stop()
        } catch (_: Exception) {
        }
    }

    private fun stopAudioTrack() {
        val track = activeAudioTrack
        activeAudioTrack = null
        if (track != null) {
            try {
                track.pause()
                track.flush()
                track.stop()
                track.release()
            } catch (_: Exception) {
            }
        }
    }

    private suspend fun synthesizeWithSystemTtsToPcm(
        text: String,
        language: TargetLanguage,
        gender: VoiceGender,
        speed: Float
    ): SynthesizedSpeech? {
        if (!ensureSystemTtsInitialized()) return null
        val tts = systemTts ?: return null

        val locale = when (language) {
            TargetLanguage.ARABIC -> Locale("ar")
            TargetLanguage.ENGLISH -> Locale.US
            TargetLanguage.RUSSIAN -> Locale("ru", "RU")
            TargetLanguage.TURKISH -> Locale("tr", "TR")
        }
        tts.language = locale
        tts.setSpeechRate(speed.coerceIn(0.75f, 1.55f))

        var matchedVoice = false
        try {
            val voices = tts.voices?.filter { it.locale.language == locale.language }.orEmpty()
            val chosen = voices.firstOrNull { v ->
                if (gender == VoiceGender.FEMALE) {
                    v.name.contains("female", ignoreCase = true) || v.name.contains("-f-", ignoreCase = true)
                } else {
                    v.name.contains("male", ignoreCase = true) || v.name.contains("-m-", ignoreCase = true)
                }
            }
            if (chosen != null) {
                tts.voice = chosen
                matchedVoice = true
            }
        } catch (_: Exception) {
        }
        tts.setPitch(
            when {
                matchedVoice -> 1.0f
                gender == VoiceGender.FEMALE -> 1.18f
                else -> 0.88f
            }
        )

        val outFile = File(context.cacheDir, "tts_export_${UUID.randomUUID()}.wav")
        val utteranceId = UUID.randomUUID().toString()
        val ok = try {
            suspendCancellableCoroutine<Boolean> { cont ->
                tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String?) {}
                    override fun onDone(id: String?) {
                        if (id == utteranceId && cont.isActive) cont.resume(true)
                    }
                    @Deprecated("Deprecated in Java")
                    override fun onError(id: String?) {
                        if (id == utteranceId && cont.isActive) cont.resume(false)
                    }
                    override fun onError(id: String?, errorCode: Int) {
                        if (id == utteranceId && cont.isActive) cont.resume(false)
                    }
                })
                tts.synthesizeToFile(text, Bundle(), outFile, utteranceId)
            }
        } catch (_: Exception) {
            false
        }

        return try {
            if (!ok || !outFile.exists() || outFile.length() <= 44) return null
            readWavMonoWithRate(outFile)
        } finally {
            outFile.delete()
        }
    }

    private fun readWavMonoWithRate(file: File): SynthesizedSpeech? {
        val bytes = file.readBytes()
        if (bytes.size <= 44) return null
        val sampleRate = ByteBuffer.wrap(bytes, 24, 4).order(ByteOrder.LITTLE_ENDIAN).int.coerceIn(8000, 48000)
        val channels = ByteBuffer.wrap(bytes, 22, 2).order(ByteOrder.LITTLE_ENDIAN).short.toInt().coerceIn(1, 2)
        var offset = 12
        var dataStart = 44
        var dataSize = bytes.size - 44
        while (offset + 8 <= bytes.size) {
            val id = String(bytes, offset, 4, Charsets.US_ASCII)
            val sz = ByteBuffer.wrap(bytes, offset + 4, 4).order(ByteOrder.LITTLE_ENDIAN).int
            if (id == "data") {
                dataStart = offset + 8
                dataSize = sz.coerceAtMost(bytes.size - dataStart)
                break
            }
            offset += 8 + sz.coerceAtLeast(0)
        }
        val shortCount = dataSize / 2
        if (shortCount <= 0) return null
        val shorts = ShortArray(shortCount)
        ByteBuffer.wrap(bytes, dataStart, shortCount * 2).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(shorts)
        val mono = if (channels == 2) {
            FloatArray(shortCount / 2) { i -> (shorts[i * 2] + shorts[i * 2 + 1]) / 65536f }
        } else {
            FloatArray(shortCount) { i -> shorts[i] / 32768f }
        }
        return SynthesizedSpeech(applyFadeEnvelope(mono, sampleRate), sampleRate)
    }

    suspend fun release() {
        stopSpeaking()
        piperMutex.withLock {
            piperPool.values.forEach { runCatching { it.release() } }
            piperPool.clear()
        }
        systemTtsMutex.withLock {
            systemTts?.shutdown()
            systemTts = null
            systemTtsReady = false
        }
    }

    companion object {
        fun computeAdaptiveSpeed(
            baseSpeed: Float,
            actualSpeechMs: Long,
            availableWindowMs: Long
        ): Float {
            if (availableWindowMs <= 0L || actualSpeechMs <= 0L) return baseSpeed.coerceIn(0.75f, 1.55f)
            val ratio = actualSpeechMs.toFloat() / (availableWindowMs * 0.92f)
            return if (ratio <= 1.0f) {
                baseSpeed.coerceIn(0.75f, 1.55f)
            } else {
                (baseSpeed * ratio).coerceIn(baseSpeed, 1.50f)
            }
        }

        fun applyFadeEnvelope(samples: FloatArray, sampleRate: Int): FloatArray {
            if (samples.size < 64) return samples
            val fadeSamples = minOf((sampleRate * 0.008f).toInt().coerceAtLeast(16), samples.size / 6)
            val out = samples.copyOf()
            for (i in 0 until fadeSamples) {
                val gain = i.toFloat() / fadeSamples.toFloat()
                out[i] *= gain
                out[out.lastIndex - i] *= gain
            }
            return out
        }
    }
}
