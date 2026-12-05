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
import okhttp3.Call
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.sqrt

data class ExtractedAudioChunk(
    val samples: FloatArray,
    val sampleRate: Int = 16000,
    val rmsEnergy: Float = 0f,
    val extractionFailed: Boolean = false
) {
    val isSilent: Boolean get() = !extractionFailed && (samples.isEmpty() || rmsEnergy < 0.0022f)
}

class AudioExtractorEngine(private val context: Context) {

    private val workDir: File = File(context.cacheDir, "audio_chunks").apply { mkdirs() }

    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    suspend fun extractWindow16kMono(
        mediaUriString: String,
        startMs: Long,
        durationMs: Long
    ): ExtractedAudioChunk = withContext(Dispatchers.IO) {
        val uri = Uri.parse(mediaUriString)
        val isRemote = uri.scheme.equals("http", ignoreCase = true) ||
            uri.scheme.equals("https", ignoreCase = true)

        if (isRemote) {
            return@withContext extractRemoteWindow16kMono(mediaUriString, startMs, durationMs)
        }

        val outWav = File(workDir, "chunk_${startMs}_${System.nanoTime()}.wav")
        try {
            val ffmpegSuccess = extractWithFfmpeg(mediaUriString, startMs, durationMs, outWav)
            if (ffmpegSuccess && outWav.exists() && outWav.length() > 44) {
                val rawSamples = readWavToFloatArray(outWav)
                val rms = computeRms(rawSamples)
                val conditioned = if (rms >= 0.0022f) normalizeSpeechAudio(rawSamples) else rawSamples
                return@withContext ExtractedAudioChunk(
                    samples = conditioned,
                    sampleRate = 16000,
                    rmsEnergy = rms,
                    extractionFailed = false
                )
            }

            // Fallback to native Android MediaExtractor + MediaCodec for local MP4/M4A/content URIs
            val fallbackRaw = extractWithMediaCodecLocal(uri, startMs, durationMs)
            val rms = computeRms(fallbackRaw)
            val conditioned = if (rms >= 0.0022f) normalizeSpeechAudio(fallbackRaw) else fallbackRaw
            ExtractedAudioChunk(
                samples = conditioned,
                sampleRate = 16000,
                rmsEnergy = rms,
                extractionFailed = false
            )
        } catch (e: Exception) {
            Log.e("AudioExtractorEngine", "Audio extraction error at $startMs ms", e)
            ExtractedAudioChunk(FloatArray(0), 16000, 0f, extractionFailed = false)
        } finally {
            outWav.delete()
        }
    }

    private fun extractRemoteWindow16kMono(
        mediaUrl: String,
        startMs: Long,
        durationMs: Long
    ): ExtractedAudioChunk {
        val headers = StreamHeaderStore.getHeaders(mediaUrl)
        val outWav = File(workDir, "remote_${startMs}_${System.nanoTime()}.wav")
        try {
            // 1. HLS (.m3u8) segment extraction via OkHttp + local FFmpegKit
            if (StreamHeaderStore.isHlsUrl(mediaUrl)) {
                val hlsOk = extractFromHls(mediaUrl, headers, startMs, durationMs, outWav)
                if (hlsOk && outWav.exists() && outWav.length() > 44) {
                    val raw = readWavToFloatArray(outWav)
                    if (raw.isNotEmpty()) {
                        val rms = computeRms(raw)
                        return ExtractedAudioChunk(
                            samples = if (rms >= 0.0022f) normalizeSpeechAudio(raw) else raw,
                            sampleRate = 16000,
                            rmsEnergy = rms,
                            extractionFailed = false
                        )
                    }
                }
            }

            // 2. Native Android MediaExtractor over HTTPS/HTTP (supports TLS, Range seek, redirects, headers)
            val codecRaw = extractWithMediaCodecRemote(mediaUrl, headers, startMs, durationMs)
            if (codecRaw.isNotEmpty()) {
                val rms = computeRms(codecRaw)
                return ExtractedAudioChunk(
                    samples = if (rms >= 0.0022f) normalizeSpeechAudio(codecRaw) else codecRaw,
                    sampleRate = 16000,
                    rmsEnergy = rms,
                    extractionFailed = false
                )
            }

            // 3. Check if non-.m3u8 URL actually returned an HLS playlist
            if (!StreamHeaderStore.isHlsUrl(mediaUrl) && looksLikeHlsResponse(mediaUrl, headers)) {
                val hlsOk = extractFromHls(mediaUrl, headers, startMs, durationMs, outWav)
                if (hlsOk && outWav.exists() && outWav.length() > 44) {
                    val raw = readWavToFloatArray(outWav)
                    if (raw.isNotEmpty()) {
                        val rms = computeRms(raw)
                        return ExtractedAudioChunk(
                            samples = if (rms >= 0.0022f) normalizeSpeechAudio(raw) else raw,
                            sampleRate = 16000,
                            rmsEnergy = rms,
                            extractionFailed = false
                        )
                    }
                }
            }

            // 4. Local OkHttp HTTP-to-HTTPS loopback proxy + FFmpegKit (handles MKV/WebM/Opus/AC3 over HTTPS)
            val proxyOk = extractWithLoopbackProxyAndFfmpeg(mediaUrl, headers, startMs, durationMs, outWav)
            if (proxyOk && outWav.exists() && outWav.length() > 44) {
                val raw = readWavToFloatArray(outWav)
                if (raw.isNotEmpty()) {
                    val rms = computeRms(raw)
                    return ExtractedAudioChunk(
                        samples = if (rms >= 0.0022f) normalizeSpeechAudio(raw) else raw,
                        sampleRate = 16000,
                        rmsEnergy = rms,
                        extractionFailed = false
                    )
                }
            }

            Log.w("AudioExtractorEngine", "All remote extraction strategies returned empty for $mediaUrl at $startMs ms")
            return ExtractedAudioChunk(FloatArray(0), 16000, 0f, extractionFailed = true)
        } catch (e: Exception) {
            Log.e("AudioExtractorEngine", "Remote extraction failed at $startMs ms", e)
            return ExtractedAudioChunk(FloatArray(0), 16000, 0f, extractionFailed = true)
        } finally {
            outWav.delete()
        }
    }

    private fun looksLikeHlsResponse(url: String, headers: Map<String, String>): Boolean {
        return try {
            val req = Request.Builder()
                .url(url)
                .apply { headers.forEach { (k, v) -> header(k, v) } }
                .header("Range", "bytes=0-511")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val ct = resp.header("Content-Type")?.lowercase(Locale.US) ?: ""
                if (ct.contains("mpegurl") || ct.contains("x-mpegurl")) return@use true
                val bodyPreview = resp.body?.string()?.take(256) ?: ""
                bodyPreview.trimStart().startsWith("#EXTM3U")
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun extractFromHls(
        playlistUrl: String,
        headers: Map<String, String>,
        startMs: Long,
        durationMs: Long,
        outWav: File
    ): Boolean {
        val tempClip = File(workDir, "hls_${startMs}_${System.nanoTime()}.ts")
        try {
            val (mediaPlaylistUrl, playlistText) = resolveHlsMediaPlaylist(playlistUrl, headers) ?: return false
            val baseHttpUrl = mediaPlaylistUrl.toHttpUrlOrNull() ?: return false

            var initMapUrl: String? = null
            var currentExtInfSec = 0.0
            var timelineMs = 0.0
            data class HlsSeg(val url: String, val startMs: Long, val endMs: Long)
            val segments = mutableListOf<HlsSeg>()

            for (rawLine in playlistText.lineSequence()) {
                val line = rawLine.trim()
                if (line.isEmpty()) continue
                if (line.startsWith("#EXT-X-MAP:", ignoreCase = true)) {
                    val uriMatch = Regex("""URI="([^"]+)"""").find(line)
                    val rel = uriMatch?.groupValues?.getOrNull(1)
                    if (rel != null) {
                        initMapUrl = baseHttpUrl.resolve(rel)?.toString()
                    }
                } else if (line.startsWith("#EXTINF:", ignoreCase = true)) {
                    val durStr = line.substringAfter(":").substringBefore(",").trim()
                    currentExtInfSec = durStr.toDoubleOrNull() ?: 4.0
                } else if (!line.startsWith("#")) {
                    val segUrl = baseHttpUrl.resolve(line)?.toString() ?: continue
                    val segStart = timelineMs.toLong()
                    val segDurMs = (currentExtInfSec * 1000.0).toLong().coerceAtLeast(1000L)
                    val segEnd = segStart + segDurMs
                    segments.add(HlsSeg(segUrl, segStart, segEnd))
                    timelineMs += segDurMs
                }
            }

            if (segments.isEmpty()) return false

            val reqEndMs = startMs + durationMs
            var selected = segments.filter { it.endMs > startMs && it.startMs < reqEndMs }
            if (selected.isEmpty()) {
                // Live sliding window playlists start from current live edge rather than 0
                selected = segments.take(2)
            }

            val firstSegStartMs = selected.first().startMs
            FileOutputStream(tempClip).use { fos ->
                if (initMapUrl != null) {
                    downloadUrlToStream(initMapUrl, headers, fos)
                }
                for (seg in selected.take(4)) {
                    downloadUrlToStream(seg.url, headers, fos)
                }
            }

            if (!tempClip.exists() || tempClip.length() < 256) return false

            val relStartSec = if (startMs >= firstSegStartMs) {
                (startMs - firstSegStartMs) / 1000.0
            } else {
                0.0
            }
            val startStr = String.format(Locale.US, "%.3f", relStartSec)
            val durStr = String.format(Locale.US, "%.3f", durationMs / 1000.0)
            val cmd = "-y -ss $startStr -t $durStr -i \"${tempClip.absolutePath}\" -vn -acodec pcm_s16le -ar 16000 -ac 1 -f wav \"${outWav.absolutePath}\""
            val session = FFmpegKit.execute(cmd)
            return ReturnCode.isSuccess(session.returnCode) && outWav.exists() && outWav.length() > 44
        } catch (e: Exception) {
            Log.w("AudioExtractorEngine", "HLS extraction failed", e)
            return false
        } finally {
            tempClip.delete()
        }
    }

    private fun resolveHlsMediaPlaylist(
        url: String,
        headers: Map<String, String>,
        depth: Int = 0
    ): Pair<String, String>? {
        if (depth > 3) return null
        val text = fetchText(url, headers) ?: return null
        if (!text.contains("#EXT-X-STREAM-INF")) {
            return url to text
        }

        val base = url.toHttpUrlOrNull() ?: return null
        // Prefer separate audio rendition if present in master playlist
        for (line in text.lineSequence()) {
            val trimmed = line.trim()
            if (trimmed.startsWith("#EXT-X-MEDIA:") && trimmed.contains("TYPE=AUDIO")) {
                val audioUri = Regex("""URI="([^"]+)"""").find(trimmed)?.groupValues?.getOrNull(1)
                if (audioUri != null) {
                    val resolved = base.resolve(audioUri)?.toString()
                    if (resolved != null) {
                        val sub = resolveHlsMediaPlaylist(resolved, headers, depth + 1)
                        if (sub != null) return sub
                    }
                }
            }
        }

        // Otherwise choose lowest-bandwidth variant for fast audio extraction
        var bestUrl: String? = null
        var bestBw = Long.MAX_VALUE
        var pendingBw: Long? = null
        for (line in text.lineSequence()) {
            val trimmed = line.trim()
            if (trimmed.startsWith("#EXT-X-STREAM-INF:")) {
                pendingBw = Regex("""BANDWIDTH=(\d+)""").find(trimmed)?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 1_000_000L
            } else if (!trimmed.startsWith("#") && trimmed.isNotEmpty() && pendingBw != null) {
                if (pendingBw < bestBw) {
                    bestBw = pendingBw
                    bestUrl = base.resolve(trimmed)?.toString()
                }
                pendingBw = null
            }
        }

        val target = bestUrl ?: return null
        return resolveHlsMediaPlaylist(target, headers, depth + 1)
    }

    private fun fetchText(url: String, headers: Map<String, String>): String? {
        val req = Request.Builder()
            .url(url)
            .apply { headers.forEach { (k, v) -> header(k, v) } }
            .build()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            return resp.body?.string()
        }
    }

    private fun downloadUrlToStream(url: String, headers: Map<String, String>, out: FileOutputStream) {
        val req = Request.Builder()
            .url(url)
            .apply { headers.forEach { (k, v) -> header(k, v) } }
            .build()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return
            resp.body?.byteStream()?.use { input ->
                input.copyTo(out, bufferSize = 16384)
            }
        }
    }

    private fun extractWithLoopbackProxyAndFfmpeg(
        mediaUrl: String,
        headers: Map<String, String>,
        startMs: Long,
        durationMs: Long,
        outWav: File
    ): Boolean {
        var serverSocket: ServerSocket? = null
        val stopped = AtomicBoolean(false)
        var proxyThread: Thread? = null
        try {
            serverSocket = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1")).apply {
                soTimeout = 1000
            }
            val port = serverSocket.localPort
            val activeCalls = java.util.Collections.synchronizedList(mutableListOf<Call>())

            proxyThread = Thread {
                while (!stopped.get()) {
                    val client: Socket = try {
                        serverSocket.accept()
                    } catch (_: Exception) {
                        continue
                    }
                    Thread {
                        handleProxyConnection(client, mediaUrl, headers, activeCalls)
                    }.apply { isDaemon = true }.start()
                }
            }.apply {
                isDaemon = true
                start()
            }

            val startSec = String.format(Locale.US, "%.3f", startMs / 1000.0)
            val durSec = String.format(Locale.US, "%.3f", durationMs / 1000.0)
            val escapedOutput = outWav.absolutePath.replace("\"", "\\\"")
            val cmd = "-y -ss $startSec -t $durSec -i \"http://127.0.0.1:$port/stream\" -vn -acodec pcm_s16le -ar 16000 -ac 1 -f wav \"$escapedOutput\""
            val session = FFmpegKit.execute(cmd)

            synchronized(activeCalls) {
                activeCalls.forEach { runCatching { it.cancel() } }
            }
            return ReturnCode.isSuccess(session.returnCode) && outWav.exists() && outWav.length() > 44
        } catch (e: Exception) {
            Log.w("AudioExtractorEngine", "Loopback proxy FFmpeg failed", e)
            return false
        } finally {
            stopped.set(true)
            runCatching { serverSocket?.close() }
            runCatching { proxyThread?.join(500) }
        }
    }

    private fun handleProxyConnection(
        client: Socket,
        mediaUrl: String,
        headers: Map<String, String>,
        activeCalls: MutableList<Call>
    ) {
        client.use { socket ->
            try {
                socket.soTimeout = 20000
                val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
                val requestLine = reader.readLine() ?: return
                val method = requestLine.substringBefore(" ").uppercase(Locale.US)
                var rangeHeader: String? = null
                while (true) {
                    val line = reader.readLine() ?: break
                    if (line.isEmpty()) break
                    if (line.startsWith("Range:", ignoreCase = true)) {
                        rangeHeader = line.substringAfter(":").trim()
                    }
                }

                val reqBuilder = Request.Builder().url(mediaUrl)
                headers.forEach { (k, v) -> reqBuilder.header(k, v) }
                if (rangeHeader != null) {
                    reqBuilder.header("Range", rangeHeader)
                }
                if (method == "HEAD") {
                    reqBuilder.head()
                }

                val call = httpClient.newCall(reqBuilder.build())
                activeCalls.add(call)
                call.execute().use { resp ->
                    val out = socket.getOutputStream()
                    val statusLine = "HTTP/1.1 ${resp.code} ${resp.message.ifBlank { "OK" }}\r\n"
                    val sb = StringBuilder(statusLine)
                    resp.header("Content-Type")?.let { sb.append("Content-Type: $it\r\n") }
                    resp.header("Content-Length")?.let { sb.append("Content-Length: $it\r\n") }
                    resp.header("Content-Range")?.let { sb.append("Content-Range: $it\r\n") }
                    sb.append("Accept-Ranges: ${resp.header("Accept-Ranges") ?: "bytes"}\r\n")
                    sb.append("Connection: close\r\n\r\n")
                    out.write(sb.toString().toByteArray(Charsets.US_ASCII))

                    if (method != "HEAD") {
                        val bodyStream = resp.body?.byteStream()
                        if (bodyStream != null) {
                            val buf = ByteArray(16384)
                            while (true) {
                                val n = bodyStream.read(buf)
                                if (n <= 0) break
                                out.write(buf, 0, n)
                            }
                        }
                    }
                    out.flush()
                }
            } catch (_: Exception) {
                // Client (FFmpegKit) closed socket after reading moov/chunk — expected on seek
            }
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

    private fun extractWithMediaCodecLocal(
        uri: Uri,
        startMs: Long,
        durationMs: Long
    ): FloatArray {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(context, uri, null)
            decodeAudioFromExtractor(extractor, startMs, durationMs)
        } catch (e: Exception) {
            Log.w("AudioExtractorEngine", "Local MediaExtractor fallback failed", e)
            FloatArray(0)
        } finally {
            runCatching { extractor.release() }
        }
    }

    private fun extractWithMediaCodecRemote(
        mediaUrl: String,
        headers: Map<String, String>,
        startMs: Long,
        durationMs: Long
    ): FloatArray {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(mediaUrl, headers)
            decodeAudioFromExtractor(extractor, startMs, durationMs)
        } catch (e: Exception) {
            Log.w("AudioExtractorEngine", "Remote MediaExtractor failed for $mediaUrl: ${e.message}")
            FloatArray(0)
        } finally {
            runCatching { extractor.release() }
        }
    }

    private fun decodeAudioFromExtractor(
        extractor: MediaExtractor,
        startMs: Long,
        durationMs: Long
    ): FloatArray {
        var codec: MediaCodec? = null
        try {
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
            var actualSampleRate = audioFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var actualChannels = audioFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(audioFormat, null, null, 0)
            codec.start()

            val pcmOut = ByteArrayOutputStream()
            val bufferInfo = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            val endUs = (startMs + durationMs) * 1000L
            val loopStartMs = System.currentTimeMillis()

            while (!outputDone) {
                if (System.currentTimeMillis() - loopStartMs > 18_000L) {
                    Log.w("AudioExtractorEngine", "MediaCodec decode timeout at $startMs ms")
                    break
                }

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
                if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val outFmt = codec.outputFormat
                    if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                        actualSampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    }
                    if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                        actualChannels = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    }
                } else if (outIdx >= 0) {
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

            val mono = if (actualChannels > 1) {
                FloatArray(shortCount / actualChannels) { i ->
                    var sum = 0f
                    for (c in 0 until actualChannels) {
                        sum += shorts[i * actualChannels + c] / 32768f
                    }
                    sum / actualChannels
                }
            } else {
                FloatArray(shortCount) { i -> shorts[i] / 32768f }
            }

            return resampleLinear(mono, actualSampleRate, 16000)
        } finally {
            try {
                codec?.stop()
                codec?.release()
            } catch (_: Exception) {
            }
        }
    }

    private fun readWavToFloatArray(wavFile: File): FloatArray {
        val bytes = wavFile.readBytes()
        if (bytes.size <= 44) return FloatArray(0)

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

    companion object {
        fun computeRms(samples: FloatArray): Float {
            if (samples.isEmpty()) return 0f
            var sumSq = 0.0
            for (s in samples) {
                sumSq += s * s
            }
            return sqrt(sumSq / samples.size).toFloat()
        }

        /**
         * Removes DC offset and applies gentle automatic gain control (AGC) so quiet
         * movie/browser dialogue reaches an optimal level for Whisper without clipping.
         */
        fun normalizeSpeechAudio(samples: FloatArray): FloatArray {
            if (samples.isEmpty()) return samples
            var sum = 0.0
            for (s in samples) sum += s
            val mean = (sum / samples.size).toFloat()

            var sumSq = 0.0
            var peak = 0f
            for (i in samples.indices) {
                val centered = samples[i] - mean
                val absVal = kotlin.math.abs(centered)
                if (absVal > peak) peak = absVal
                sumSq += centered * centered
            }
            val rms = sqrt(sumSq / samples.size).toFloat()
            if (rms < 1e-5f || peak < 1e-5f) return samples

            val desiredRms = 0.10f
            val targetGain = (desiredRms / rms).coerceIn(1.0f, 5.5f)
            val safePeakGain = if (peak * targetGain > 0.94f) 0.94f / peak else targetGain
            val gain = maxOf(1.0f, safePeakGain)

            return FloatArray(samples.size) { i ->
                ((samples[i] - mean) * gain).coerceIn(-0.96f, 0.96f)
            }
        }
    }
}
