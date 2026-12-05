package com.example.engine

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.util.Log
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.FFmpegKitConfig
import com.arthenica.ffmpegkit.ReturnCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import kotlin.math.sqrt

data class ExtractedAudioChunk(
    val samples: FloatArray,
    val sampleRate: Int = 16000,
    val rmsEnergy: Float = 0f
) {
    val isSilent: Boolean get() = samples.isEmpty() || rmsEnergy < 0.0035f
}

class AudioExtractorEngine(private val context: Context) {

    private val workDir: File = File(context.cacheDir, "audio_chunks").apply { mkdirs() }

    suspend fun extractWindow16kMono(
        mediaUriString: String,
        startMs: Long,
        durationMs: Long
    ): ExtractedAudioChunk = withContext(Dispatchers.IO) {
        val outWav = File(workDir, "chunk_${startMs}_${System.nanoTime()}.wav")
        try {
            val ffmpegSuccess = extractWithFfmpeg(mediaUriString, startMs, durationMs, outWav)
            if (ffmpegSuccess && outWav.exists() && outWav.length() > 44) {
                val samples = readWavToFloatArray(outWav)
                return@withContext ExtractedAudioChunk(
                    samples = samples,
                    sampleRate = 16000,
                    rmsEnergy = computeRms(samples)
                )
            }

            // Fallback to native Android MediaExtractor + MediaCodec for local MP4/M4A/content URIs
            val fallbackSamples = extractWithMediaCodec(mediaUriString, startMs, durationMs)
            ExtractedAudioChunk(
                samples = fallbackSamples,
                sampleRate = 16000,
                rmsEnergy = computeRms(fallbackSamples)
            )
        } catch (e: Exception) {
            Log.e("AudioExtractorEngine", "Audio extraction error at $startMs ms", e)
            ExtractedAudioChunk(FloatArray(0), 16000, 0f)
        } finally {
            outWav.delete()
        }
    }

    private fun extractWithFfmpeg(
        mediaUriString: String,
        startMs: Long,
        durationMs: Long,
        outWav: File
    ): Boolean {
        val uri = Uri.parse(mediaUriString)
        val inputArg = if (uri.scheme == "content") {
            FFmpegKitConfig.getSafParameterForRead(context, uri)
        } else {
            mediaUriString
        } ?: return false

        val startSec = String.format(Locale.US, "%.3f", startMs / 1000.0)
        val durSec = String.format(Locale.US, "%.3f", durationMs / 1000.0)
        val escapedInput = inputArg.replace("\"", "\\\"")
        val escapedOutput = outWav.absolutePath.replace("\"", "\\\"")

        val cmd = "-y -ss $startSec -t $durSec -i \"$escapedInput\" -vn -acodec pcm_s16le -ar 16000 -ac 1 -f wav \"$escapedOutput\""
        val session = FFmpegKit.execute(cmd)
        val ok = ReturnCode.isSuccess(session.returnCode)
        if (!ok) {
            Log.w("AudioExtractorEngine", "FFmpegKit failed (${session.returnCode}): ${session.failStackTrace}")
        }
        return ok
    }

    private fun extractWithMediaCodec(
        mediaUriString: String,
        startMs: Long,
        durationMs: Long
    ): FloatArray {
        val uri = Uri.parse(mediaUriString)
        if (uri.scheme == "http" || uri.scheme == "https") {
            // Remote streams should use FFmpegKit; avoid blocking MediaExtractor on raw HTTP streams
            return FloatArray(0)
        }

        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(context, uri, null)
            var audioTrackIndex = -1
            var audioFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    audioFormat = fmt
                    break
                }
            }
            if (audioTrackIndex < 0 || audioFormat == null) return FloatArray(0)

            extractor.selectTrack(audioTrackIndex)
            extractor.seekTo(startMs * 1000L, MediaExtractor.SEEK_TO_CLOSEST_SYNC)

            val mime = audioFormat.getString(MediaFormat.KEY_MIME) ?: return FloatArray(0)
            val srcSampleRate = audioFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            val srcChannels = audioFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(audioFormat, null, null, 0)
            codec.start()

            val pcmOut = ByteArrayOutputStream()
            val bufferInfo = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            val endUs = (startMs + durationMs) * 1000L

            while (!outputDone) {
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(5000)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)!!
                        val sampleSize = extractor.readSampleData(inBuf, 0)
                        val sampleTimeUs = extractor.sampleTime
                        if (sampleSize < 0 || sampleTimeUs > endUs) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(inIdx, 0, sampleSize, sampleTimeUs, 0)
                            extractor.advance()
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(bufferInfo, 5000)
                if (outIdx >= 0) {
                    val outBuf = codec.getOutputBuffer(outIdx)
                    if (outBuf != null && bufferInfo.size > 0 && bufferInfo.presentationTimeUs >= startMs * 1000L) {
                        val chunk = ByteArray(bufferInfo.size)
                        outBuf.position(bufferInfo.offset)
                        outBuf.limit(bufferInfo.offset + bufferInfo.size)
                        outBuf.get(chunk)
                        pcmOut.write(chunk)
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        outputDone = true
                    }
                }
            }

            val rawBytes = pcmOut.toByteArray()
            if (rawBytes.isEmpty()) return FloatArray(0)

            val shortCount = rawBytes.size / 2
            val shorts = ShortArray(shortCount)
            ByteBuffer.wrap(rawBytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(shorts)

            val mono = if (srcChannels > 1) {
                FloatArray(shortCount / srcChannels) { i ->
                    var sum = 0f
                    for (c in 0 until srcChannels) {
                        sum += shorts[i * srcChannels + c] / 32768f
                    }
                    sum / srcChannels
                }
            } else {
                FloatArray(shortCount) { i -> shorts[i] / 32768f }
            }

            return resampleLinear(mono, srcSampleRate, 16000)
        } finally {
            try {
                codec?.stop()
                codec?.release()
            } catch (_: Exception) {
            }
            extractor.release()
        }
    }

    private fun readWavToFloatArray(wavFile: File): FloatArray {
        val bytes = wavFile.readBytes()
        if (bytes.size <= 44) return FloatArray(0)

        // Locate "data" subchunk safely instead of assuming fixed 44-byte header
        var offset = 12
        var dataStart = 44
        var dataSize = bytes.size - 44
        while (offset + 8 <= bytes.size) {
            val chunkId = String(bytes, offset, 4, Charsets.US_ASCII)
            val chunkSize = ByteBuffer.wrap(bytes, offset + 4, 4).order(ByteOrder.LITTLE_ENDIAN).int
            if (chunkId == "data") {
                dataStart = offset + 8
                dataSize = chunkSize.coerceAtMost(bytes.size - dataStart)
                break
            }
            offset += 8 + chunkSize.coerceAtLeast(0)
        }

        if (dataSize <= 0 || dataStart >= bytes.size) return FloatArray(0)
        val sampleCount = dataSize / 2
        val shorts = ShortArray(sampleCount)
        ByteBuffer.wrap(bytes, dataStart, sampleCount * 2)
            .order(ByteOrder.LITTLE_ENDIAN)
            .asShortBuffer()
            .get(shorts)
        return FloatArray(sampleCount) { i -> shorts[i] / 32768.0f }
    }

    private fun resampleLinear(input: FloatArray, srcRate: Int, dstRate: Int): FloatArray {
        if (srcRate == dstRate || input.isEmpty()) return input
        val ratio = srcRate.toDouble() / dstRate.toDouble()
        val outLen = (input.size / ratio).toInt().coerceAtLeast(1)
        return FloatArray(outLen) { i ->
            val srcPos = i * ratio
            val idx0 = srcPos.toInt().coerceIn(0, input.lastIndex)
            val idx1 = (idx0 + 1).coerceIn(0, input.lastIndex)
            val frac = (srcPos - idx0).toFloat()
            input[idx0] * (1f - frac) + input[idx1] * frac
        }
    }

    private fun computeRms(samples: FloatArray): Float {
        if (samples.isEmpty()) return 0f
        var sumSq = 0.0
        for (s in samples) {
            sumSq += s * s
        }
        return sqrt(sumSq / samples.size).toFloat()
    }
}
