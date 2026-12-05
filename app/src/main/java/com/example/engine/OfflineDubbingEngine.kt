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
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.resume

class OfflineDubbingEngine(
    private val context: Context,
    private val downloadManager: ModelDownloadManager
) {
    private val piperMutex = Mutex()
    private var piperTts: OfflineTts? = null
    private var loadedPiperId: String? = null

    @Volatile
    private var activeAudioTrack: AudioTrack? = null

    private var systemTts: TextToSpeech? = null
    private var systemTtsReady = false
    private val systemTtsMutex = Mutex()

    fun isPiperInstalled(language: TargetLanguage, gender: VoiceGender): Boolean {
        val spec = ModelCatalog.findPiperVoice(language, gender) ?: return false
        return downloadManager.isArchiveModelInstalled(spec) &&
            downloadManager.resolveEspeakDataDir() != null
    }

    suspend fun speakDubbed(
        text: String,
        targetLanguage: TargetLanguage,
        voiceGender: VoiceGender,
        volume: Float,
        speed: Float,
        onDuckingChanged: (Boolean) -> Unit
    ) {
        val cleaned = text.trim()
        if (cleaned.isEmpty() || volume <= 0.01f) return

        // Prefer Piper neural voice when downloaded; if Arabic Female is requested, try Android female voice first or Piper Arabic Kareem
        val spec = ModelCatalog.findPiperVoice(targetLanguage, voiceGender)
        val canUsePiper = spec != null &&
            downloadManager.isArchiveModelInstalled(spec) &&
            downloadManager.resolveEspeakDataDir() != null &&
            !(targetLanguage == TargetLanguage.ARABIC && voiceGender == VoiceGender.FEMALE && hasSystemFemaleArabicVoice())

        if (canUsePiper && spec != null) {
            val played = speakWithPiper(
                spec = spec,
                text = cleaned,
                volume = volume,
                speed = speed,
                onDuckingChanged = onDuckingChanged
            )
            if (played) return
        }

        // Seamless offline fallback to Android system TextToSpeech
        speakWithSystemTts(
            text = cleaned,
            language = targetLanguage,
            gender = voiceGender,
            volume = volume,
            speed = speed,
            onDuckingChanged = onDuckingChanged
        )
    }

    private suspend fun speakWithPiper(
        spec: AiModelSpec,
        text: String,
        volume: Float,
        speed: Float,
        onDuckingChanged: (Boolean) -> Unit
    ): Boolean = withContext(Dispatchers.Default) {
        try {
            val generated = piperMutex.withLock {
                ensurePiperLoaded(spec)
                val engine = piperTts ?: return@withContext false
                engine.generate(text = text, sid = 0, speed = speed.coerceIn(0.75f, 1.5f))
            }
            if (generated.samples.isEmpty()) return@withContext false

            onDuckingChanged(true)
            playFloatPcm(generated.samples, generated.sampleRate, volume)
            true
        } catch (e: Exception) {
            Log.e("OfflineDubbingEngine", "Piper TTS failed for ${spec.id}", e)
            false
        } finally {
            onDuckingChanged(false)
        }
    }

    private fun ensurePiperLoaded(spec: AiModelSpec) {
        if (piperTts != null && loadedPiperId == spec.id) return
        piperTts?.release()
        piperTts = null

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

        piperTts = OfflineTts(assetManager = null, config = ttsConfig)
        loadedPiperId = spec.id
        Log.i("OfflineDubbingEngine", "Loaded Piper TTS: ${spec.id}")
    }

    private fun playFloatPcm(samples: FloatArray, sampleRate: Int, volume: Float) {
        stopAudioTrack()
        val byteLen = samples.size * 4
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_FLOAT
        ).coerceAtLeast(4096)

        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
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

    private fun hasSystemFemaleArabicVoice(): Boolean {
        val tts = systemTts ?: return false
        return try {
            tts.voices?.any { v ->
                v.locale.language == "ar" &&
                    (v.name.contains("female", ignoreCase = true) ||
                        v.name.contains("-f-", ignoreCase = true) ||
                        v.name.contains("sara", ignoreCase = true) ||
                        v.name.contains("salma", ignoreCase = true))
            } == true
        } catch (_: Exception) {
            false
        }
    }

    private suspend fun speakWithSystemTts(
        text: String,
        language: TargetLanguage,
        gender: VoiceGender,
        volume: Float,
        speed: Float,
        onDuckingChanged: (Boolean) -> Unit
    ) {
        if (!ensureSystemTtsInitialized()) return
        val tts = systemTts ?: return

        val locale = when (language) {
            TargetLanguage.ARABIC -> Locale("ar")
            TargetLanguage.ENGLISH -> Locale.US
            TargetLanguage.RUSSIAN -> Locale("ru", "RU")
        }
        tts.language = locale
        tts.setSpeechRate(speed.coerceIn(0.75f, 1.5f))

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

    suspend fun release() {
        stopSpeaking()
        piperMutex.withLock {
            piperTts?.release()
            piperTts = null
            loadedPiperId = null
        }
        systemTtsMutex.withLock {
            systemTts?.shutdown()
            systemTts = null
            systemTtsReady = false
        }
    }
}
