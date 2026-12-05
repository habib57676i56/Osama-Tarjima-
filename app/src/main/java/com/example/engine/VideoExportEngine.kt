package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.SurfaceTexture
import android.graphics.Typeface
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.GLUtils
import android.opengl.Matrix
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.Log
import android.view.Surface
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.FFmpegKitConfig
import com.arthenica.ffmpegkit.ReturnCode
import com.example.data.local.SubtitleSegmentEntity
import com.example.data.local.VideoItemEntity
import com.example.model.AppPreferences
import com.example.model.SubtitleStyle
import com.example.model.VideoExportMode
import com.example.model.VoiceGender
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import java.nio.FloatBuffer
import java.util.Locale
import kotlin.math.abs

class VideoExportEngine(
    private val context: Context,
    private val dubbingEngine: OfflineDubbingEngine
) {
    private val workDir: File = File(context.cacheDir, "video_exports").apply { mkdirs() }

    suspend fun exportVideo(
        video: VideoItemEntity,
        segments: List<SubtitleSegmentEntity>,
        durationMs: Long,
        prefs: AppPreferences,
        mode: VideoExportMode,
        outputUri: Uri,
        onProgress: (progress: Float, detail: String) -> Unit
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val tempSource = if (video.isRemoteUrl) {
            File(workDir, "src_${System.nanoTime()}.mp4")
        } else {
            null
        }
        val tempDubWav = File(workDir, "dub_${System.nanoTime()}.wav")
        val tempOrigWav = File(workDir, "orig_${System.nanoTime()}.wav")
        val tempSrt = File(workDir, "subs_${System.nanoTime()}.srt")
        val tempOutMp4 = File(workDir, "out_${System.nanoTime()}.mp4")

        try {
            val activeSegments = segments
                .filter { it.translatedText.isNotBlank() || it.originalText.isNotBlank() }
                .sortedBy { it.startMs }
            if (activeSegments.isEmpty()) {
                return@withContext Result.failure(IllegalStateException("NO_SUBTITLES_TO_EXPORT"))
            }

            // Prepare local readable input for MediaExtractor/FFmpegKit (downloads stream if URL)
            val localInputPath: String? = if (video.isRemoteUrl) {
                onProgress(0.05f, "Downloading video stream...")
                val remuxCmd = "-y -i \"${video.uriString.replace("\"", "\\\"")}\" -c copy \"${tempSource!!.absolutePath}\""
                val remuxSession = FFmpegKit.execute(remuxCmd)
                if (ReturnCode.isSuccess(remuxSession.returnCode) && tempSource.exists() && tempSource.length() > 1024) {
                    tempSource.absolutePath
                } else {
                    null
                }
            } else {
                null
            }

            val wantsDub = mode == VideoExportMode.DUBBED_ONLY || mode == VideoExportMode.DUBBED_AND_SUBTITLED
            val wantsBurnedSubs = mode == VideoExportMode.SUBTITLED_BURNED || mode == VideoExportMode.DUBBED_AND_SUBTITLED

            // Step 1: Build mixed dubbed audio WAV if requested
            var readyDubWav: File? = null
            if (wantsDub) {
                onProgress(0.10f, "Extracting & ducking original audio...")
                val ffmpegIn = localInputPath ?: resolveFfmpegReadArg(video.uriString)
                    ?: return@withContext Result.failure(IllegalStateException("CANNOT_READ_VIDEO"))

                val extractOk = extractFullAudioWav24k(ffmpegIn, tempOrigWav)
                val targetRate = 24000
                val estDurMs = maxOf(
                    durationMs,
                    activeSegments.maxOfOrNull { it.endMs } ?: 0L,
                    if (extractOk) wavDurationMs(tempOrigWav, targetRate) else 0L
                ).coerceAtLeast(1000L)

                val totalSamples = ((estDurMs * targetRate) / 1000L).toInt().coerceAtLeast(targetRate)
                val mixBuffer = FloatArray(totalSamples)

                if (extractOk && tempOrigWav.exists()) {
                    val origSamples = readMonoWavFloats(tempOrigWav)
                    val baseOrigGain = prefs.originalVolume.coerceIn(0f, 1f)
                    val copyLen = minOf(origSamples.size, mixBuffer.size)
                    for (i in 0 until copyLen) {
                        mixBuffer[i] = origSamples[i] * baseOrigGain
                    }
                }

                // Synthesize each translated line and blend with smooth ducking envelope
                val totalSegs = activeSegments.size
                for ((idx, seg) in activeSegments.withIndex()) {
                    val text = seg.translatedText.ifBlank { seg.originalText }
                    if (text.isBlank()) continue
                    val prog = 0.15f + (0.35f * (idx.toFloat() / totalSegs.coerceAtLeast(1)))
                    onProgress(prog, "Dubbing ${idx + 1}/$totalSegs...")

                    val gender = if (prefs.autoSpeakerGender && seg.speakerGenderCode.isNotBlank()) {
                        VoiceGender.fromCode(seg.speakerGenderCode)
                    } else {
                        prefs.voiceGender
                    }
                    val slotMs = (seg.endMs - seg.startMs).coerceAtLeast(1800L)
                    val synth = dubbingEngine.synthesizeSegmentPcm(
                        text = text,
                        targetLanguage = prefs.targetLanguage,
                        voiceGender = gender,
                        speed = prefs.dubbingSpeed,
                        maxWindowMs = slotMs
                    ) ?: continue

                    val resampled = if (synth.sampleRate != targetRate) {
                        resampleLinear(synth.samples, synth.sampleRate, targetRate)
                    } else {
                        synth.samples
                    }

                    val startSample = ((seg.startMs * targetRate) / 1000L).toInt().coerceIn(0, mixBuffer.lastIndex)
                    val endSample = (startSample + resampled.size).coerceAtMost(mixBuffer.size)
                    val duckFactor = if (prefs.autoDucking) 0.22f else 1.0f
                    val dubGain = prefs.dubbingVolume.coerceIn(0.1f, 1.35f)

                    // Ramp ducking smoothly over 80ms edges
                    val rampSamples = (targetRate * 0.08f).toInt().coerceAtLeast(64)
                    for (s in startSample until endSample) {
                        val rel = s - startSample
                        val distEnd = endSample - 1 - s
                        val env = when {
                            rel < rampSamples -> rel.toFloat() / rampSamples
                            distEnd < rampSamples -> distEnd.toFloat() / rampSamples
                            else -> 1f
                        }
                        val curDuck = 1f - (1f - duckFactor) * env
                        val origPart = mixBuffer[s] * curDuck
                        val dubPart = resampled[rel] * dubGain
                        mixBuffer[s] = (origPart + dubPart).coerceIn(-0.98f, 0.98f)
                    }
                }

                writeMonoWav16Bit(mixBuffer, targetRate, tempDubWav)
                readyDubWav = tempDubWav
            }

            // Step 2: Export Video Track
            val exportedOk: Boolean = if (!wantsBurnedSubs && readyDubWav != null) {
                onProgress(0.60f, "Muxing dubbed MP4 video...")
                muxVideoWithWav(
                    videoUriOrPath = localInputPath ?: video.uriString,
                    dubbedWav = readyDubWav,
                    outputMp4 = tempOutMp4
                )
            } else if (wantsBurnedSubs) {
                onProgress(0.55f, "Rendering on-screen subtitles onto video...")
                val burned = transcodeVideoWithBurnedSubtitles(
                    videoUriOrPath = localInputPath ?: video.uriString,
                    segments = activeSegments,
                    subtitleStyle = prefs.subtitleStyle,
                    replacementWav = readyDubWav,
                    outputMp4 = tempOutMp4,
                    onSubProgress = { f ->
                        onProgress(0.55f + f * 0.40f, "Encoding MP4 ${(f * 100).toInt()}%...")
                    }
                )
                if (burned) {
                    true
                } else {
                    // Clean fallback: lossless video copy + embedded mov_text subtitle stream (+ dubbed audio if selected)
                    onProgress(0.75f, "Muxing MP4 with embedded subtitles...")
                    tempSrt.writeText(
                        SrtExporter.toSrtString(activeSegments, includeOriginal = prefs.subtitleStyle.showBilingual),
                        Charsets.UTF_8
                    )
                    muxSoftSubtitleMp4(
                        videoUriOrPath = localInputPath ?: video.uriString,
                        srtFile = tempSrt,
                        dubbedWav = readyDubWav,
                        outputMp4 = tempOutMp4
                    )
                }
            } else {
                false
            }

            if (!exportedOk || !tempOutMp4.exists() || tempOutMp4.length() < 1024L) {
                return@withContext Result.failure(IllegalStateException("EXPORT_MUX_FAILED"))
            }

            onProgress(0.96f, "Saving video file...")
            context.contentResolver.openOutputStream(outputUri)?.use { out ->
                tempOutMp4.inputStream().use { input ->
                    input.copyTo(out, bufferSize = 32768)
                }
            } ?: return@withContext Result.failure(IllegalStateException("CANNOT_OPEN_OUTPUT_URI"))

            onProgress(1.0f, "Done")
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e("VideoExportEngine", "Export failed", e)
            Result.failure(e)
        } finally {
            tempSource?.delete()
            tempDubWav.delete()
            tempOrigWav.delete()
            tempSrt.delete()
            tempOutMp4.delete()
        }
    }

    private fun resolveFfmpegReadArg(uriString: String): String? {
        val uri = Uri.parse(uriString)
        return if (uri.scheme == "content") {
            FFmpegKitConfig.getSafParameterForRead(context, uri)
        } else {
            uriString
        }
    }

    private fun extractFullAudioWav24k(ffmpegInput: String, outWav: File): Boolean {
        val escIn = ffmpegInput.replace("\"", "\\\"")
        val escOut = outWav.absolutePath.replace("\"", "\\\"")
        val cmd = "-y -i \"$escIn\" -vn -acodec pcm_s16le -ar 24000 -ac 1 -f wav \"$escOut\""
        val session = FFmpegKit.execute(cmd)
        return ReturnCode.isSuccess(session.returnCode) && outWav.exists() && outWav.length() > 44
    }

    private fun muxVideoWithWav(videoUriOrPath: String, dubbedWav: File, outputMp4: File): Boolean {
        val ffmpegIn = if (videoUriOrPath.startsWith("/")) videoUriOrPath else resolveFfmpegReadArg(videoUriOrPath)
        if (ffmpegIn != null) {
            val cmd = "-y -i \"${ffmpegIn.replace("\"", "\\\"")}\" -i \"${dubbedWav.absolutePath}\" " +
                "-map 0:v:0 -map 1:a:0 -c:v copy -c:a aac -b:a 192k -movflags +faststart -shortest \"${outputMp4.absolutePath}\""
            val session = FFmpegKit.execute(cmd)
            if (ReturnCode.isSuccess(session.returnCode) && outputMp4.exists() && outputMp4.length() > 1024L) {
                return true
            }
        }
        // Native MediaExtractor + AAC MediaCodec + MediaMuxer fallback
        return muxNativeCopyVideoWithWav(videoUriOrPath, dubbedWav, outputMp4)
    }

    private fun muxSoftSubtitleMp4(
        videoUriOrPath: String,
        srtFile: File,
        dubbedWav: File?,
        outputMp4: File
    ): Boolean {
        val ffmpegIn = if (videoUriOrPath.startsWith("/")) videoUriOrPath else resolveFfmpegReadArg(videoUriOrPath)
            ?: return false
        val cmd = if (dubbedWav != null) {
            "-y -i \"${ffmpegIn.replace("\"", "\\\"")}\" -i \"${dubbedWav.absolutePath}\" -i \"${srtFile.absolutePath}\" " +
                "-map 0:v:0 -map 1:a:0 -map 2:s:0 -c:v copy -c:a aac -b:a 192k -c:s mov_text -movflags +faststart -shortest \"${outputMp4.absolutePath}\""
        } else {
            "-y -i \"${ffmpegIn.replace("\"", "\\\"")}\" -i \"${srtFile.absolutePath}\" " +
                "-map 0:v:0 -map 0:a? -map 1:s:0 -c:v copy -c:a copy -c:s mov_text -movflags +faststart \"${outputMp4.absolutePath}\""
        }
        val session = FFmpegKit.execute(cmd)
        return ReturnCode.isSuccess(session.returnCode) && outputMp4.exists() && outputMp4.length() > 1024L
    }

    private fun openMediaExtractor(videoUriOrPath: String): MediaExtractor {
        val extractor = MediaExtractor()
        val uri = Uri.parse(videoUriOrPath)
        if (videoUriOrPath.startsWith("/")) {
            extractor.setDataSource(videoUriOrPath)
        } else if (uri.scheme.equals("http", ignoreCase = true) || uri.scheme.equals("https", ignoreCase = true)) {
            extractor.setDataSource(videoUriOrPath, StreamHeaderStore.getHeaders(videoUriOrPath))
        } else {
            extractor.setDataSource(context, uri, null)
        }
        return extractor
    }

    private fun muxNativeCopyVideoWithWav(
        videoUriOrPath: String,
        dubbedWav: File,
        outputMp4: File
    ): Boolean {
        var extractor: MediaExtractor? = null
        var muxer: MediaMuxer? = null
        return try {
            extractor = openMediaExtractor(videoUriOrPath)
            var videoTrack = -1
            var videoFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                if (fmt.getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true) {
                    videoTrack = i
                    videoFormat = fmt
                    break
                }
            }
            if (videoTrack < 0 || videoFormat == null) return false

            muxer = MediaMuxer(outputMp4.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val rot = if (videoFormat.containsKey(MediaFormat.KEY_ROTATION)) {
                videoFormat.getInteger(MediaFormat.KEY_ROTATION)
            } else 0
            if (rot != 0) muxer.setOrientationHint(rot)

            val outVideoIdx = muxer.addTrack(videoFormat)
            val aacFormat = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, 24000, 1).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, 160_000)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
            }
            val aacEncoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
            aacEncoder.configure(aacFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            aacEncoder.start()

            // Prime AAC format by flushing/reading first output format change, or encode after start?
            // MediaMuxer needs all tracks added before start(). Encode WAV to ADTS/raw AAC frames in memory first!
            val aacFrames = encodeWavToAacFrames(dubbedWav, aacEncoder)
            val actualAudioFmt = aacFrames.outputFormat ?: aacFormat
            val outAudioIdx = muxer.addTrack(actualAudioFmt)

            muxer.start()

            extractor.selectTrack(videoTrack)
            val buf = ByteBuffer.allocateDirect(1024 * 1024)
            val info = MediaCodec.BufferInfo()
            while (true) {
                val size = extractor.readSampleData(buf, 0)
                if (size < 0) break
                info.offset = 0
                info.size = size
                info.presentationTimeUs = extractor.sampleTime
                info.flags = if ((extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                    MediaCodec.BUFFER_FLAG_KEY_FRAME
                } else 0
                muxer.writeSampleData(outVideoIdx, buf, info)
                extractor.advance()
            }

            for ((bytes, ptsUs, flags) in aacFrames.packets) {
                val ab = ByteBuffer.wrap(bytes)
                info.set(0, bytes.size, ptsUs, flags)
                muxer.writeSampleData(outAudioIdx, ab, info)
            }

            true
        } catch (e: Exception) {
            Log.e("VideoExportEngine", "Native mux fallback failed", e)
            false
        } finally {
            runCatching { muxer?.stop(); muxer?.release() }
            runCatching { extractor?.release() }
        }
    }

    /**
     * Hardware-accelerated OpenGL ES subtitle burn-in transcoder:
     * Decodes video -> SurfaceTexture -> GL quad + Android Canvas/StaticLayout Arabic/RTL subtitle texture ->
     * H.264 MediaCodec encoder -> MediaMuxer (+ dubbed or original audio).
     */
    private fun transcodeVideoWithBurnedSubtitles(
        videoUriOrPath: String,
        segments: List<SubtitleSegmentEntity>,
        subtitleStyle: SubtitleStyle,
        replacementWav: File?,
        outputMp4: File,
        onSubProgress: (Float) -> Unit
    ): Boolean {
        var videoExtractor: MediaExtractor? = null
        var audioExtractor: MediaExtractor? = null
        var decoder: MediaCodec? = null
        var encoder: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var eglHelper: BurnInEglRenderer? = null

        return try {
            videoExtractor = openMediaExtractor(videoUriOrPath)
            var videoTrack = -1
            var inVideoFmt: MediaFormat? = null
            var audioTrack = -1
            var inAudioFmt: MediaFormat? = null

            for (i in 0 until videoExtractor.trackCount) {
                val fmt = videoExtractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("video/") && videoTrack < 0) {
                    videoTrack = i
                    inVideoFmt = fmt
                } else if (mime.startsWith("audio/") && audioTrack < 0) {
                    audioTrack = i
                    inAudioFmt = fmt
                }
            }
            if (videoTrack < 0 || inVideoFmt == null) return false

            val rawW = inVideoFmt.getInteger(MediaFormat.KEY_WIDTH)
            val rawH = inVideoFmt.getInteger(MediaFormat.KEY_HEIGHT)
            val rotation = if (inVideoFmt.containsKey(MediaFormat.KEY_ROTATION)) {
                inVideoFmt.getInteger(MediaFormat.KEY_ROTATION)
            } else 0
            val durationUs = if (inVideoFmt.containsKey(MediaFormat.KEY_DURATION)) {
                inVideoFmt.getLong(MediaFormat.KEY_DURATION).coerceAtLeast(1_000_000L)
            } else 60_000_000L

            // Normalize even dimensions and cap >1080p down cleanly so device hardware encoder succeeds reliably
            var encW = rawW
            var encH = rawH
            val maxDim = maxOf(encW, encH)
            if (maxDim > 1920) {
                val scale = 1920f / maxDim.toFloat()
                encW = (encW * scale).toInt()
                encH = (encH * scale).toInt()
            }
            encW = (encW / 2) * 2
            encH = (encH / 2) * 2
            if (encW < 16 || encH < 16) return false

            val encBitrate = (encW * encH * 4).coerceIn(1_500_000, 8_000_000)
            val frameRate = if (inVideoFmt.containsKey(MediaFormat.KEY_FRAME_RATE)) {
                inVideoFmt.getInteger(MediaFormat.KEY_FRAME_RATE).coerceIn(20, 60)
            } else 30

            val outVideoFmt = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, encW, encH).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, encBitrate)
                setInteger(MediaFormat.KEY_FRAME_RATE, frameRate)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
            }

            encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            encoder.configure(outVideoFmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val encInputSurface = encoder.createInputSurface()
            encoder.start()

            eglHelper = BurnInEglRenderer(encInputSurface, encW, encH, rotation)
            val decOutputSurface = eglHelper.decoderOutputSurface

            val inMime = inVideoFmt.getString(MediaFormat.KEY_MIME)!!
            decoder = MediaCodec.createDecoderByType(inMime)
            decoder.configure(inVideoFmt, decOutputSurface, null, 0)
            decoder.start()

            // Prepare optional AAC encoded audio or raw audio track
            var preEncodedAac: EncodedAudioResult? = null
            if (replacementWav != null) {
                val aacFmt = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, 24000, 1).apply {
                    setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                    setInteger(MediaFormat.KEY_BIT_RATE, 160_000)
                    setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
                }
                val aacCodec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
                aacCodec.configure(aacFmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                aacCodec.start()
                preEncodedAac = encodeWavToAacFrames(replacementWav, aacCodec)
            }

            muxer = MediaMuxer(outputMp4.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            if (rotation != 0) muxer.setOrientationHint(rotation)

            var muxVideoTrack = -1
            var muxAudioTrack = -1
            var muxerStarted = false

            videoExtractor.selectTrack(videoTrack)

            val decBufInfo = MediaCodec.BufferInfo()
            val encBufInfo = MediaCodec.BufferInfo()
            var inputDone = false
            var decodeDone = false
            var encodeDone = false

            var cachedSegId = Long.MIN_VALUE
            var subtitleBitmap: Bitmap? = null

            while (!encodeDone) {
                if (!inputDone) {
                    val inIdx = decoder.dequeueInputBuffer(5000)
                    if (inIdx >= 0) {
                        val ib = decoder.getInputBuffer(inIdx)!!
                        val sz = videoExtractor.readSampleData(ib, 0)
                        if (sz < 0) {
                            decoder.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            decoder.queueInputBuffer(inIdx, 0, sz, videoExtractor.sampleTime, 0)
                            videoExtractor.advance()
                        }
                    }
                }

                // Drain encoder outputs first
                var drainEnc = true
                while (drainEnc) {
                    val encIdx = encoder.dequeueOutputBuffer(encBufInfo, if (decodeDone) 5000 else 0)
                    when {
                        encIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> drainEnc = false
                        encIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            if (muxerStarted) {
                                drainEnc = false
                            } else {
                                muxVideoTrack = muxer.addTrack(encoder.outputFormat)
                                if (preEncodedAac != null) {
                                    muxAudioTrack = muxer.addTrack(
                                        preEncodedAac.outputFormat ?: MediaFormat.createAudioFormat(
                                            MediaFormat.MIMETYPE_AUDIO_AAC, 24000, 1
                                        )
                                    )
                                } else if (inAudioFmt != null) {
                                    val audioMime = inAudioFmt.getString(MediaFormat.KEY_MIME) ?: ""
                                    if (audioMime == MediaFormat.MIMETYPE_AUDIO_AAC || audioMime == "audio/mp4a-latm") {
                                        muxAudioTrack = muxer.addTrack(inAudioFmt)
                                    }
                                }
                                muxer.start()
                                muxerStarted = true
                            }
                        }
                        encIdx >= 0 -> {
                            val ob = encoder.getOutputBuffer(encIdx)
                            if ((encBufInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                                encBufInfo.size = 0
                            }
                            if (encBufInfo.size > 0 && muxerStarted && ob != null) {
                                ob.position(encBufInfo.offset)
                                ob.limit(encBufInfo.offset + encBufInfo.size)
                                muxer.writeSampleData(muxVideoTrack, ob, encBufInfo)
                                onSubProgress((encBufInfo.presentationTimeUs.toFloat() / durationUs.toFloat()).coerceIn(0f, 0.96f))
                            }
                            encoder.releaseOutputBuffer(encIdx, false)
                            if ((encBufInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                encodeDone = true
                                drainEnc = false
                            }
                        }
                    }
                }

                if (!decodeDone) {
                    val decIdx = decoder.dequeueOutputBuffer(decBufInfo, 5000)
                    if (decIdx >= 0) {
                        val doRender = decBufInfo.size != 0 && (decBufInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) == 0
                        decoder.releaseOutputBuffer(decIdx, doRender)
                        if (doRender) {
                            val ptsMs = decBufInfo.presentationTimeUs / 1000L
                            val seg = segments.firstOrNull { ptsMs in it.startMs until it.endMs }
                            val segKey = seg?.id ?: -1L
                            if (segKey != cachedSegId) {
                                cachedSegId = segKey
                                subtitleBitmap?.recycle()
                                subtitleBitmap = if (seg != null && (seg.translatedText.isNotBlank() || seg.originalText.isNotBlank())) {
                                    renderSubtitleOverlayBitmap(
                                        width = encW,
                                        height = encH,
                                        rotationDegrees = rotation,
                                        segment = seg,
                                        style = subtitleStyle
                                    )
                                } else {
                                    null
                                }
                            }
                            eglHelper.drawFrame(subtitleBitmap, decBufInfo.presentationTimeUs * 1000L)
                        }
                        if ((decBufInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            decodeDone = true
                            encoder.signalEndOfInputStream()
                        }
                    }
                }
            }

            // Copy/write audio track if muxer started and audio track added
            if (muxerStarted && muxAudioTrack >= 0) {
                val info = MediaCodec.BufferInfo()
                if (preEncodedAac != null) {
                    for ((bytes, ptsUs, flags) in preEncodedAac.packets) {
                        info.set(0, bytes.size, ptsUs, flags)
                        muxer.writeSampleData(muxAudioTrack, ByteBuffer.wrap(bytes), info)
                    }
                } else if (audioTrack >= 0) {
                    audioExtractor = openMediaExtractor(videoUriOrPath)
                    audioExtractor.selectTrack(audioTrack)
                    val ab = ByteBuffer.allocateDirect(256 * 1024)
                    while (true) {
                        val sz = audioExtractor.readSampleData(ab, 0)
                        if (sz < 0) break
                        info.offset = 0
                        info.size = sz
                        info.presentationTimeUs = audioExtractor.sampleTime
                        info.flags = if ((audioExtractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                            MediaCodec.BUFFER_FLAG_KEY_FRAME
                        } else 0
                        muxer.writeSampleData(muxAudioTrack, ab, info)
                        audioExtractor.advance()
                    }
                }
            }

            subtitleBitmap?.recycle()
            muxerStarted
        } catch (t: Throwable) {
            Log.e("VideoExportEngine", "Burn-in transcode failed, falling back to soft subtitles", t)
            false
        } finally {
            runCatching { eglHelper?.release() }
            runCatching { decoder?.stop(); decoder?.release() }
            runCatching { encoder?.stop(); encoder?.release() }
            runCatching { muxer?.stop(); muxer?.release() }
            runCatching { videoExtractor?.release() }
            runCatching { audioExtractor?.release() }
        }
    }

    private fun renderSubtitleOverlayBitmap(
        width: Int,
        height: Int,
        rotationDegrees: Int,
        segment: SubtitleSegmentEntity,
        style: SubtitleStyle
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.TRANSPARENT)

        val uprightW = if (rotationDegrees == 90 || rotationDegrees == 270) height else width
        val uprightH = if (rotationDegrees == 90 || rotationDegrees == 270) width else height

        canvas.save()
        when (rotationDegrees) {
            90 -> {
                canvas.translate(width.toFloat(), 0f)
                canvas.rotate(90f)
            }
            180 -> {
                canvas.translate(width.toFloat(), height.toFloat())
                canvas.rotate(180f)
            }
            270 -> {
                canvas.translate(0f, height.toFloat())
                canvas.rotate(270f)
            }
        }

        val scaleFactor = (uprightW.toFloat() / 640f).coerceIn(0.65f, 2.5f)
        val mainText = segment.translatedText.ifBlank { segment.originalText }
        val secondaryText = if (style.showBilingual && segment.originalText.isNotBlank() && segment.originalText != mainText) {
            segment.originalText
        } else {
            ""
        }

        val maxBoxW = (uprightW * style.maxWidthFraction.coerceIn(0.65f, 0.96f)).toInt()
        val horizPad = (18f * scaleFactor).toInt()
        val textLayoutW = (maxBoxW - horizPad * 2).coerceAtLeast(100)

        val mainPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = style.textColorArgb
            textSize = style.fontSizeSp * scaleFactor * 1.15f
            typeface = if (style.boldShadow) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            if (style.boldShadow) {
                setShadowLayer(4f * scaleFactor, 2f * scaleFactor, 2f * scaleFactor, Color.BLACK)
            }
        }
        val mainLayout = StaticLayout.Builder
            .obtain(mainText, 0, mainText.length, mainPaint, textLayoutW)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setLineSpacing(0f, style.lineSpacingMultiplier.coerceIn(1.0f, 1.5f))
            .setMaxLines(style.maxLines.coerceIn(1, 5))
            .build()

        var secLayout: StaticLayout? = null
        if (secondaryText.isNotEmpty()) {
            val secPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(
                    215,
                    Color.red(style.textColorArgb),
                    Color.green(style.textColorArgb),
                    Color.blue(style.textColorArgb)
                )
                textSize = style.fontSizeSp * scaleFactor * 0.85f
                typeface = Typeface.DEFAULT
            }
            secLayout = StaticLayout.Builder
                .obtain(secondaryText, 0, secondaryText.length, secPaint, textLayoutW)
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setMaxLines(2)
                .build()
        }

        val vertPad = (12f * scaleFactor).toInt()
        val gap = if (secLayout != null) (6f * scaleFactor).toInt() else 0
        val totalH = mainLayout.height + (secLayout?.height ?: 0) + gap + vertPad * 2
        val maxLineW = maxOf(
            (0 until mainLayout.lineCount).maxOfOrNull { mainLayout.getLineWidth(it) } ?: 0f,
            secLayout?.let { s -> (0 until s.lineCount).maxOfOrNull { s.getLineWidth(it) } } ?: 0f
        )
        val boxW = (maxLineW + horizPad * 2f).coerceIn(160f, maxBoxW.toFloat())
        val left = (uprightW - boxW) / 2f

        val topY = if (style.dragVerticalFraction in 0.04f..0.94f) {
            ((uprightH - totalH) * style.dragVerticalFraction).coerceIn(12f, (uprightH - totalH - 12f).coerceAtLeast(12f))
        } else if (style.positionTop) {
            (uprightH * 0.08f).coerceAtLeast(16f)
        } else {
            (uprightH - totalH - uprightH * 0.08f).coerceAtLeast(16f)
        }

        val bgAlpha = (style.backgroundAlpha.coerceIn(0f, 1f) * 255).toInt()
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(
                bgAlpha,
                Color.red(style.backgroundColorArgb),
                Color.green(style.backgroundColorArgb),
                Color.blue(style.backgroundColorArgb)
            )
            style.let { }
        }
        val radius = 14f * scaleFactor
        canvas.drawRoundRect(RectF(left, topY, left + boxW, topY + totalH), radius, radius, bgPaint)

        val textOriginX = (uprightW - textLayoutW) / 2f
        canvas.save()
        canvas.translate(textOriginX, topY + vertPad)
        mainLayout.draw(canvas)
        if (secLayout != null) {
            canvas.translate(0f, (mainLayout.height + gap).toFloat())
            secLayout.draw(canvas)
        }
        canvas.restore()
        canvas.restore()
        return bitmap
    }

    private data class EncodedAacPacket(val bytes: ByteArray, val ptsUs: Long, val flags: Int)
    private data class EncodedAudioResult(val outputFormat: MediaFormat?, val packets: List<EncodedAacPacket>)

    private fun encodeWavToAacFrames(wavFile: File, encoder: MediaCodec): EncodedAudioResult {
        val packets = ArrayList<EncodedAacPacket>()
        var outputFormat: MediaFormat? = null
        try {
            val rawBytes = wavFile.readBytes()
            val pcmDataOffset = 44.coerceAtMost(rawBytes.size)
            val totalShorts = (rawBytes.size - pcmDataOffset) / 2
            val bytesPerSample = 2
            val sampleRate = 24000
            val info = MediaCodec.BufferInfo()
            var offsetBytes = pcmDataOffset
            var inputDone = false
            var outputDone = false
            var ptsSamples = 0L

            while (!outputDone) {
                if (!inputDone) {
                    val inIdx = encoder.dequeueInputBuffer(5000)
                    if (inIdx >= 0) {
                        val ib = encoder.getInputBuffer(inIdx)!!
                        val remain = rawBytes.size - offsetBytes
                        if (remain <= 0 || totalShorts <= 0) {
                            encoder.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            val chunk = minOf(remain, ib.capacity()).let { it - (it % bytesPerSample) }
                            ib.clear()
                            ib.put(rawBytes, offsetBytes, chunk)
                            val ptsUs = (ptsSamples * 1_000_000L) / sampleRate
                            encoder.queueInputBuffer(inIdx, 0, chunk, ptsUs, 0)
                            offsetBytes += chunk
                            ptsSamples += (chunk / bytesPerSample)
                        }
                    }
                }

                val outIdx = encoder.dequeueOutputBuffer(info, 5000)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        outputFormat = encoder.outputFormat
                    }
                    outIdx >= 0 -> {
                        val ob = encoder.getOutputBuffer(outIdx)
                        if (ob != null && info.size > 0 && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                            val arr = ByteArray(info.size)
                            ob.position(info.offset)
                            ob.limit(info.offset + info.size)
                            ob.get(arr)
                            packets.add(EncodedAacPacket(arr, info.presentationTimeUs, info.flags))
                        }
                        encoder.releaseOutputBuffer(outIdx, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                }
            }
        } finally {
            runCatching { encoder.stop(); encoder.release() }
        }
        return EncodedAudioResult(outputFormat, packets)
    }

    private fun readMonoWavFloats(wavFile: File): FloatArray {
        val bytes = wavFile.readBytes()
        if (bytes.size <= 44) return FloatArray(0)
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
        val count = dataSize / 2
        if (count <= 0) return FloatArray(0)
        val shorts = ShortArray(count)
        ByteBuffer.wrap(bytes, dataStart, count * 2).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(shorts)
        return FloatArray(count) { i -> shorts[i] / 32768f }
    }

    private fun wavDurationMs(wavFile: File, sampleRate: Int): Long {
        if (!wavFile.exists() || wavFile.length() <= 44) return 0L
        val samples = (wavFile.length() - 44) / 2L
        return (samples * 1000L) / sampleRate
    }

    private fun writeMonoWav16Bit(samples: FloatArray, sampleRate: Int, outFile: File) {
        val dataSize = samples.size * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(36 + dataSize)
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16)
            putShort(1)
            putShort(1)
            putInt(sampleRate)
            putInt(sampleRate * 2)
            putShort(2)
            putShort(16)
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(dataSize)
        }.array()

        FileOutputStream(outFile).use { fos ->
            fos.write(header)
            val chunkBuf = ByteArray(16384)
            var idx = 0
            while (idx < samples.size) {
                var pos = 0
                while (idx < samples.size && pos + 2 <= chunkBuf.size) {
                    val s = (samples[idx].coerceIn(-1f, 1f) * 32767f).toInt().toShort()
                    chunkBuf[pos++] = (s.toInt() and 0xFF).toByte()
                    chunkBuf[pos++] = ((s.toInt() shr 8) and 0xFF).toByte()
                    idx++
                }
                fos.write(chunkBuf, 0, pos)
            }
        }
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
}

/**
 * Self-contained EGL14 + GLES 2.0 helper that renders a decoded SurfaceTexture frame
 * and alpha-blends a bitmap subtitle overlay onto the MediaCodec H.264 encoder Surface.
 */
private class BurnInEglRenderer(
    private val encoderSurface: Surface,
    private val width: Int,
    private val height: Int,
    rotationDegrees: Int
) : SurfaceTexture.OnFrameAvailableListener {

    private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE

    private var extTextureId = 0
    private var subTextureId = 0
    private val surfaceTexture: SurfaceTexture
    val decoderOutputSurface: Surface

    private val frameSyncLock = ReentrantLock()
    private val frameCondition = frameSyncLock.newCondition()
    private var frameAvailable = false

    private val extProgram: Int
    private val subProgram: Int
    private val vertexBuf: FloatBuffer
    private val stMatrix = FloatArray(16)
    private val identityMatrix = FloatArray(16).apply { Matrix.setIdentityM(this, 0) }
    private var lastUploadedBitmapHash = 0

    init {
        val coords = floatArrayOf(
            // X, Y, Z, U, V
            -1f, -1f, 0f, 0f, 0f,
            1f, -1f, 0f, 1f, 0f,
            -1f, 1f, 0f, 0f, 1f,
            1f, 1f, 0f, 1f, 1f
        )
        vertexBuf = ByteBuffer.allocateDirect(coords.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .put(coords)
        vertexBuf.position(0)

        eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val ver = IntArray(2)
        check(EGL14.eglInitialize(eglDisplay, ver, 0, ver, 1))
        val cfgAttribs = intArrayOf(
            EGL14.EGL_RED_SIZE, 8,
            EGL14.EGL_GREEN_SIZE, 8,
            EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            0x3142, 1, // EGL_RECORDABLE_ANDROID
            EGL14.EGL_NONE
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val numCfg = IntArray(1)
        check(EGL14.eglChooseConfig(eglDisplay, cfgAttribs, 0, configs, 0, 1, numCfg, 0))
        val ctxAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
        eglContext = EGL14.eglCreateContext(eglDisplay, configs[0], EGL14.EGL_NO_CONTEXT, ctxAttribs, 0)
        eglSurface = EGL14.eglCreateWindowSurface(eglDisplay, configs[0], encoderSurface, intArrayOf(EGL14.EGL_NONE), 0)
        check(EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext))

        val texIds = IntArray(2)
        GLES20.glGenTextures(2, texIds, 0)
        extTextureId = texIds[0]
        subTextureId = texIds[1]

        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, extTextureId)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, subTextureId)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

        extProgram = buildProgram(VERTEX_SHADER, FRAGMENT_EXT_SHADER)
        subProgram = buildProgram(VERTEX_SHADER, FRAGMENT_2D_SHADER)

        surfaceTexture = SurfaceTexture(extTextureId)
        surfaceTexture.setOnFrameAvailableListener(this)
        decoderOutputSurface = Surface(surfaceTexture)
    }

    override fun onFrameAvailable(st: SurfaceTexture?) {
        frameSyncLock.withLock {
            frameAvailable = true
            frameCondition.signalAll()
        }
    }

    fun drawFrame(subtitleBitmap: Bitmap?, presentationTimeNs: Long) {
        frameSyncLock.withLock {
            val deadline = System.currentTimeMillis() + 2500L
            while (!frameAvailable && System.currentTimeMillis() < deadline) {
                frameCondition.await(200, TimeUnit.MILLISECONDS)
            }
            frameAvailable = false
        }

        EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)
        surfaceTexture.updateTexImage()
        surfaceTexture.getTransformMatrix(stMatrix)

        GLES20.glViewport(0, 0, width, height)
        GLES20.glClearColor(0f, 0f, 0f, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        GLES20.glDisable(GLES20.GL_BLEND)

        // Draw decoded video frame
        drawQuad(extProgram, GLES11Ext.GL_TEXTURE_EXTERNAL_OES, extTextureId, stMatrix)

        // Blend subtitle overlay if active
        if (subtitleBitmap != null && !subtitleBitmap.isRecycled) {
            val hash = subtitleBitmap.hashCode()
            if (hash != lastUploadedBitmapHash) {
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, subTextureId)
                GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, subtitleBitmap, 0)
                lastUploadedBitmapHash = hash
            }
            GLES20.glEnable(GLES20.GL_BLEND)
            GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
            // Flip Y for Bitmap -> OpenGL UV
            val flipY = FloatArray(16)
            Matrix.setIdentityM(flipY, 0)
            Matrix.translateM(flipY, 0, 0f, 1f, 0f)
            Matrix.scaleM(flipY, 0, 1f, -1f, 1f)
            drawQuad(subProgram, GLES20.GL_TEXTURE_2D, subTextureId, flipY)
            GLES20.glDisable(GLES20.GL_BLEND)
        }

        android.opengl.EGLExt.eglPresentationTimeANDROID(eglDisplay, eglSurface, presentationTimeNs)
        EGL14.eglSwapBuffers(eglDisplay, eglSurface)
    }

    private fun drawQuad(program: Int, texTarget: Int, texId: Int, stMat: FloatArray) {
        GLES20.glUseProgram(program)
        val aPos = GLES20.glGetAttribLocation(program, "aPosition")
        val aTex = GLES20.glGetAttribLocation(program, "aTextureCoord")
        val uMvp = GLES20.glGetUniformLocation(program, "uMVPMatrix")
        val uSt = GLES20.glGetUniformLocation(program, "uSTMatrix")

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(texTarget, texId)

        vertexBuf.position(0)
        GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT, false, 20, vertexBuf)
        GLES20.glEnableVertexAttribArray(aPos)

        vertexBuf.position(3)
        GLES20.glVertexAttribPointer(aTex, 2, GLES20.GL_FLOAT, false, 20, vertexBuf)
        GLES20.glEnableVertexAttribArray(aTex)

        GLES20.glUniformMatrix4fv(uMvp, 1, false, identityMatrix, 0)
        GLES20.glUniformMatrix4fv(uSt, 1, false, stMat, 0)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
    }

    fun release() {
        runCatching { decoderOutputSurface.release() }
        runCatching { surfaceTexture.release() }
        if (eglDisplay !== EGL14.EGL_NO_DISPLAY) {
            EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            EGL14.eglDestroySurface(eglDisplay, eglSurface)
            EGL14.eglDestroyContext(eglDisplay, eglContext)
            EGL14.eglReleaseThread()
            EGL14.eglTerminate(eglDisplay)
        }
        eglDisplay = EGL14.EGL_NO_DISPLAY
        eglContext = EGL14.EGL_NO_CONTEXT
        eglSurface = EGL14.EGL_NO_SURFACE
    }

    companion object {
        private const val VERTEX_SHADER = """
            uniform mat4 uMVPMatrix;
            uniform mat4 uSTMatrix;
            attribute vec4 aPosition;
            attribute vec4 aTextureCoord;
            varying vec2 vTextureCoord;
            void main() {
                gl_Position = uMVPMatrix * aPosition;
                vTextureCoord = (uSTMatrix * aTextureCoord).xy;
            }
        """

        private const val FRAGMENT_EXT_SHADER = """
            #extension GL_OES_EGL_image_external : require
            precision mediump float;
            varying vec2 vTextureCoord;
            uniform samplerExternalOES sTexture;
            void main() {
                gl_FragColor = texture2D(sTexture, vTextureCoord);
            }
        """

        private const val FRAGMENT_2D_SHADER = """
            precision mediump float;
            varying vec2 vTextureCoord;
            uniform sampler2D sTexture;
            void main() {
                gl_FragColor = texture2D(sTexture, vTextureCoord);
            }
        """

        private fun buildProgram(vs: String, fs: String): Int {
            val v = compileShader(GLES20.GL_VERTEX_SHADER, vs)
            val f = compileShader(GLES20.GL_FRAGMENT_SHADER, fs)
            val p = GLES20.glCreateProgram()
            GLES20.glAttachShader(p, v)
            GLES20.glAttachShader(p, f)
            GLES20.glLinkProgram(p)
            return p
        }

        private fun compileShader(type: Int, src: String): Int {
            val s = GLES20.glCreateShader(type)
            GLES20.glShaderSource(s, src)
            GLES20.glCompileShader(s)
            return s
        }
    }
}
