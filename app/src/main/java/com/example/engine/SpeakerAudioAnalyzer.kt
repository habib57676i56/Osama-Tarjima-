package com.example.engine

import com.example.model.VoiceGender
import kotlin.math.abs
import kotlin.math.sqrt

object SpeakerAudioAnalyzer {

    /**
     * Applies a fast 90Hz high-pass filter to attenuate low-frequency rumble/background music,
     * an adaptive ambient noise-floor soft expander when [noiseSuppression] is enabled,
     * and gentle RMS/peak normalization so speech stays crisp for Whisper.
     */
    fun conditionSpeechForAsr(
        samples: FloatArray,
        sampleRate: Int = 16000,
        noiseSuppression: Boolean = true
    ): FloatArray {
        if (samples.isEmpty()) return samples

        // 1. Remove DC offset
        var sum = 0.0
        for (s in samples) sum += s
        val mean = (sum / samples.size).toFloat()

        // 2. 1st-order IIR high-pass filter (~90 Hz at 16 kHz) to remove rumble/AC hum/bass thump
        val hpAlpha = if (sampleRate >= 16000) 0.965f else 0.94f
        val filtered = FloatArray(samples.size)
        var prevX = samples[0] - mean
        var prevY = 0f
        filtered[0] = prevX
        for (i in 1 until samples.size) {
            val x = samples[i] - mean
            val y = hpAlpha * (prevY + x - prevX)
            filtered[i] = y
            prevX = x
            prevY = y
        }

        // 3. Adaptive soft noise-floor gating for background chatter / crowd / fan noise
        if (noiseSuppression && filtered.size >= 640) {
            val frameLen = (sampleRate / 50).coerceAtLeast(160) // 20ms frames
            val numFrames = filtered.size / frameLen
            if (numFrames >= 4) {
                val frameRms = FloatArray(numFrames)
                for (f in 0 until numFrames) {
                    val start = f * frameLen
                    var sSq = 0.0
                    for (j in 0 until frameLen) {
                        val v = filtered[start + j]
                        sSq += v * v
                    }
                    frameRms[f] = sqrt(sSq / frameLen).toFloat()
                }
                val sortedRms = frameRms.sorted()
                val noiseFloor = sortedRms[(numFrames * 0.15f).toInt().coerceIn(0, numFrames - 1)]
                val speechThreshold = maxOf(noiseFloor * 1.9f, 0.0045f)

                if (noiseFloor > 0.0008f) {
                    var prevGain = 1f
                    for (f in 0 until numFrames) {
                        val r = frameRms[f]
                        val targetGain = when {
                            r >= speechThreshold -> 1.0f
                            r <= noiseFloor * 1.05f -> 0.22f
                            else -> {
                                val t = (r - noiseFloor * 1.05f) / (speechThreshold - noiseFloor * 1.05f)
                                0.22f + 0.78f * t
                            }
                        }
                        val start = f * frameLen
                        for (j in 0 until frameLen) {
                            val interp = prevGain + (targetGain - prevGain) * (j.toFloat() / frameLen)
                            filtered[start + j] *= interp
                        }
                        prevGain = targetGain
                    }
                }
            }
        }

        // 4. Gentle AGC normalization without clipping
        var sumSq = 0.0
        var peak = 0f
        for (v in filtered) {
            val a = abs(v)
            if (a > peak) peak = a
            sumSq += v * v
        }
        val rms = sqrt(sumSq / filtered.size).toFloat()
        if (rms < 1e-5f || peak < 1e-5f) return filtered

        val desiredRms = 0.105f
        val targetGain = (desiredRms / rms).coerceIn(1.0f, 5.5f)
        val safePeakGain = if (peak * targetGain > 0.94f) 0.94f / peak else targetGain
        val finalGain = maxOf(1.0f, safePeakGain)

        return FloatArray(filtered.size) { i ->
            (filtered[i] * finalGain).coerceIn(-0.96f, 0.96f)
        }
    }

    /**
     * Estimates the dominant speaker's vocal gender using fast normalized autocorrelation
     * pitch (F0) tracking across voiced speech frames.
     *
     * Adult male F0: ~80-165 Hz; adult female F0: ~168-300 Hz.
     * Returns null when speech is too short, silent, or noisy to classify reliably.
     */
    fun detectSpeakerGender(samples: FloatArray, sampleRate: Int = 16000): VoiceGender? {
        if (samples.size < sampleRate / 4) return null

        val frameLen = (sampleRate / 40).coerceAtLeast(240) // 25ms frame
        val step = (sampleRate / 30).coerceAtLeast(320)     // ~33ms step
        val lagMin = (sampleRate / 300).coerceAtLeast(20)
        val lagMax = (sampleRate / 78).coerceAtMost(samples.size / 3)
        if (lagMax <= lagMin + 4) return null

        val pitchesHz = ArrayList<Float>(32)
        var pos = 0
        var checkedFrames = 0
        val maxFramesToInspect = 70

        while (pos + frameLen + lagMax < samples.size && checkedFrames < maxFramesToInspect) {
            // Frame energy check
            var e0 = 0.0
            for (i in 0 until frameLen) {
                val v = samples[pos + i]
                e0 += v * v
            }
            val rms = sqrt(e0 / frameLen).toFloat()
            if (rms >= 0.010f) {
                checkedFrames++
                var bestLag = -1
                var bestCorr = 0f

                for (lag in lagMin..lagMax) {
                    var num = 0.0
                    var eLag = 0.0
                    for (i in 0 until frameLen) {
                        val a = samples[pos + i]
                        val b = samples[pos + i + lag]
                        num += a * b
                        eLag += b * b
                    }
                    val denom = sqrt(e0 * eLag)
                    if (denom > 1e-8) {
                        val corr = (num / denom).toFloat()
                        if (corr > bestCorr) {
                            bestCorr = corr
                            bestLag = lag
                        }
                    }
                }

                if (bestLag > 0 && bestCorr >= 0.46f) {
                    val f0 = sampleRate.toFloat() / bestLag.toFloat()
                    if (f0 in 78f..300f) {
                        pitchesHz.add(f0)
                    }
                }
            }
            pos += step
        }

        if (pitchesHz.size < 3) return null
        pitchesHz.sort()
        val medianF0 = pitchesHz[pitchesHz.size / 2]
        return if (medianF0 >= 168f) VoiceGender.FEMALE else VoiceGender.MALE
    }
}
