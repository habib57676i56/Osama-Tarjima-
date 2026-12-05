package com.example.engine

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.sqrt

enum class CaptureAudioMode {
    NONE,
    INTERNAL_PLAYBACK,
    MICROPHONE
}

data class CapturedSpeechChunk(
    val samples: FloatArray,
    val capturedAtMs: Long = System.currentTimeMillis()
)

object BrowserAudioCaptureBus {
    private val busScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _isCapturing = MutableStateFlow(false)
    val isCapturing: StateFlow<Boolean> = _isCapturing.asStateFlow()

    private val _captureMode = MutableStateFlow(CaptureAudioMode.NONE)
    val captureMode: StateFlow<CaptureAudioMode> = _captureMode.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    private val _audioChunks = MutableSharedFlow<CapturedSpeechChunk>(
        extraBufferCapacity = 2,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val audioChunks: SharedFlow<CapturedSpeechChunk> = _audioChunks.asSharedFlow()

    @Volatile
    var suppressCaptureForDubbing: Boolean = false

    private var micJob: Job? = null

    fun setState(capturing: Boolean, mode: CaptureAudioMode, error: String? = null) {
        _isCapturing.value = capturing
        _captureMode.value = mode
        _lastError.value = error
    }

    fun emitChunk(samples: FloatArray) {
        if (samples.isNotEmpty()) {
            _audioChunks.tryEmit(CapturedSpeechChunk(samples, System.currentTimeMillis()))
        }
    }

    fun startProjectionCapture(context: Context, resultCode: Int, data: Intent) {
        stopMicCapture()
        val intent = Intent(context, BrowserAudioCaptureService::class.java).apply {
            action = BrowserAudioCaptureService.ACTION_START_PROJECTION
            putExtra(BrowserAudioCaptureService.EXTRA_RESULT_CODE, resultCode)
            putExtra(BrowserAudioCaptureService.EXTRA_RESULT_DATA, data)
        }
        ContextCompat.startForegroundService(context, intent)
    }

    @SuppressLint("MissingPermission")
    fun startMicCapture() {
        stopMicCapture()
        _lastError.value = null
        micJob = busScope.launch {
            var recorder: AudioRecord? = null
            try {
                val sampleRate = 16000
                val minBuf = AudioRecord.getMinBufferSize(
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                ).coerceAtLeast(sampleRate)
                recorder = AudioRecord(
                    MediaRecorder.AudioSource.MIC,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minBuf * 2
                )
                if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                    setState(false, CaptureAudioMode.NONE, "Mic initialization failed")
                    return@launch
                }
                recorder.startRecording()
                setState(true, CaptureAudioMode.MICROPHONE)
                streamAudioRecordIntoBus(recorder) { isActive }
            } catch (e: Exception) {
                Log.e("BrowserAudioCapture", "Mic capture error", e)
                setState(false, CaptureAudioMode.NONE, e.message)
            } finally {
                runCatching { recorder?.stop() }
                runCatching { recorder?.release() }
                if (_captureMode.value == CaptureAudioMode.MICROPHONE) {
                    setState(false, CaptureAudioMode.NONE)
                }
            }
        }
    }

    fun stopMicCapture() {
        micJob?.cancel()
        micJob = null
        if (_captureMode.value == CaptureAudioMode.MICROPHONE) {
            setState(false, CaptureAudioMode.NONE)
        }
    }

    fun stopAll(context: Context) {
        stopMicCapture()
        val stopIntent = Intent(context, BrowserAudioCaptureService::class.java).apply {
            action = BrowserAudioCaptureService.ACTION_STOP
        }
        runCatching { context.startService(stopIntent) }
        setState(false, CaptureAudioMode.NONE)
    }

    internal fun streamAudioRecordIntoBus(recorder: AudioRecord, keepRunning: () -> Boolean) {
        val sampleRate = 16000
        val frameSize = 800 // 50ms at 16kHz for faster pause detection & lower latency
        val frameShorts = ShortArray(frameSize)
        val maxSamples = (sampleRate * 2.4f).toInt() // 2.4s max chunk for near-instant live dubbing
        val minSpeechFlushSamples = (sampleRate * 0.80f).toInt()
        val buffer = ArrayList<Float>(maxSamples)
        var speechFrameCount = 0
        var trailingSilenceFrames = 0

        while (keepRunning()) {
            val read = recorder.read(frameShorts, 0, frameSize)
            if (read <= 0) {
                try {
                    Thread.sleep(15)
                } catch (_: InterruptedException) {
                    break
                }
                continue
            }

            if (suppressCaptureForDubbing) {
                continue
            }

            var sumSq = 0.0
            for (i in 0 until read) {
                val f = frameShorts[i] / 32768f
                buffer.add(f)
                sumSq += f * f
            }
            val frameRms = sqrt(sumSq / read).toFloat()
            if (frameRms >= 0.0030f) {
                speechFrameCount++
                trailingSilenceFrames = 0
            } else {
                trailingSilenceFrames++
            }

            // Flush immediately after a 250ms natural pause once >= 0.80s of speech was captured
            val hitNaturalPause = buffer.size >= minSpeechFlushSamples &&
                speechFrameCount >= 3 &&
                trailingSilenceFrames >= 5

            if (buffer.size >= maxSamples || hitNaturalPause) {
                if (speechFrameCount >= 2) {
                    emitChunk(buffer.toFloatArray())
                }
                buffer.clear()
                speechFrameCount = 0
                trailingSilenceFrames = 0
            }
        }
    }
}

class BrowserAudioCaptureService : Service() {

    companion object {
        const val ACTION_START_PROJECTION = "com.example.action.START_PROJECTION_AUDIO"
        const val ACTION_STOP = "com.example.action.STOP_PROJECTION_AUDIO"
        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_RESULT_DATA = "extra_result_data"
        private const val CHANNEL_ID = "osama_browser_audio_capture"
        private const val NOTIFICATION_ID = 4401
    }

    private var mediaProjection: MediaProjection? = null
    private var audioRecord: AudioRecord? = null
    private var captureThread: Thread? = null

    @Volatile
    private var running = false

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            stopCaptureAndSelf()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopCaptureAndSelf()
                return START_NOT_STICKY
            }
            ACTION_START_PROJECTION -> {
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                val resultData: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(EXTRA_RESULT_DATA)
                }
                startForegroundInternal()
                if (resultCode == Activity.RESULT_OK && resultData != null) {
                    startInternalAudioCapture(resultCode, resultData)
                } else {
                    BrowserAudioCaptureBus.setState(false, CaptureAudioMode.NONE, "Capture canceled")
                    stopSelf()
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun startForegroundInternal() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                "OSAMA TRANSLATE Live Audio",
                NotificationManager.IMPORTANCE_LOW
            )
            nm.createNotificationChannel(channel)
        }

        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopPendingIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, BrowserAudioCaptureService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("OSAMA TRANSLATE")
            .setContentText("Live browser video translation active")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setOngoing(true)
            .setContentIntent(openAppIntent)
            .addAction(android.R.drawable.ic_media_pause, "Stop", stopPendingIntent)
            .build()

        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
    }

    @SuppressLint("MissingPermission")
    private fun startInternalAudioCapture(resultCode: Int, resultData: Intent) {
        stopResourcesOnly()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            BrowserAudioCaptureBus.setState(false, CaptureAudioMode.NONE)
            stopSelf()
            return
        }

        try {
            val mgr = getSystemService(MediaProjectionManager::class.java)
            val projection = mgr.getMediaProjection(resultCode, resultData)
            if (projection == null) {
                BrowserAudioCaptureBus.setState(false, CaptureAudioMode.NONE, "MediaProjection unavailable")
                stopSelf()
                return
            }

            projection.registerCallback(projectionCallback, Handler(Looper.getMainLooper()))
            mediaProjection = projection

            val captureConfig = AudioPlaybackCaptureConfiguration.Builder(projection)
                .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                .addMatchingUsage(AudioAttributes.USAGE_GAME)
                .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                .build()

            val sampleRate = 16000
            val audioFormat = AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(sampleRate)
                .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                .build()

            val minBuf = AudioRecord.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(sampleRate)

            val record = AudioRecord.Builder()
                .setAudioFormat(audioFormat)
                .setBufferSizeInBytes(minBuf * 2)
                .setAudioPlaybackCaptureConfig(captureConfig)
                .build()

            if (record.state != AudioRecord.STATE_INITIALIZED) {
                BrowserAudioCaptureBus.setState(false, CaptureAudioMode.NONE, "AudioPlaybackCapture failed")
                stopCaptureAndSelf()
                return
            }

            audioRecord = record
            running = true
            record.startRecording()
            BrowserAudioCaptureBus.setState(true, CaptureAudioMode.INTERNAL_PLAYBACK)

            captureThread = Thread {
                try {
                    BrowserAudioCaptureBus.streamAudioRecordIntoBus(record) { running }
                } catch (e: Exception) {
                    Log.e("BrowserAudioCapture", "Projection capture loop failed", e)
                }
            }.apply {
                isDaemon = true
                name = "OsamaBrowserAudioCapture"
                start()
            }
        } catch (e: Exception) {
            Log.e("BrowserAudioCapture", "Failed to start internal audio capture", e)
            BrowserAudioCaptureBus.setState(false, CaptureAudioMode.NONE, e.message)
            stopCaptureAndSelf()
        }
    }

    private fun stopResourcesOnly() {
        running = false
        runCatching { captureThread?.join(400) }
        captureThread = null
        runCatching { audioRecord?.stop() }
        runCatching { audioRecord?.release() }
        audioRecord = null
        runCatching { mediaProjection?.unregisterCallback(projectionCallback) }
        runCatching { mediaProjection?.stop() }
        mediaProjection = null
    }

    private fun stopCaptureAndSelf() {
        stopResourcesOnly()
        BrowserAudioCaptureBus.setState(false, CaptureAudioMode.NONE)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        stopResourcesOnly()
        if (BrowserAudioCaptureBus.captureMode.value == CaptureAudioMode.INTERNAL_PLAYBACK) {
            BrowserAudioCaptureBus.setState(false, CaptureAudioMode.NONE)
        }
        super.onDestroy()
    }
}
